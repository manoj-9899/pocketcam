"""Pure-Python ISO/IEC 18004 QR Code encoder (Byte mode, EC Level M, Versions 1-8)."""

from __future__ import annotations

# GF(256) with primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11D)
_GF_EXP = [0] * 512
_GF_LOG = [0] * 256
_x = 1
for _i in range(255):
    _GF_EXP[_i] = _x
    _GF_LOG[_x] = _i
    _x <<= 1
    if _x & 0x100:
        _x ^= 0x11D
for _i in range(255, 512):
    _GF_EXP[_i] = _GF_EXP[_i - 255]


def _gf_mul(a: int, b: int) -> int:
    if a == 0 or b == 0:
        return 0
    return _GF_EXP[_GF_LOG[a] + _GF_LOG[b]]


def _rs_generator_poly(degree: int) -> list[int]:
    poly = [1]
    for i in range(degree):
        root = _GF_EXP[i]
        next_poly = [0] * (len(poly) + 1)
        for j, coeff in enumerate(poly):
            next_poly[j] ^= coeff
            next_poly[j + 1] ^= _gf_mul(coeff, root)
        poly = next_poly
    return poly


def _rs_remainder(data: list[int], ec_count: int) -> list[int]:
    gen = _rs_generator_poly(ec_count)
    res = list(data) + [0] * ec_count
    for i in range(len(data)):
        factor = res[i]
        if factor != 0:
            for j in range(1, len(gen)):
                res[i + j] ^= _gf_mul(gen[j], factor)
    return res[len(data) :]


# Version 1..8 EC-M parameters:
# (total_data_cw, ec_cw_per_block, g1_blocks, g1_data, g2_blocks, g2_data, align_coords)
_VERSION_M_SPECS: dict[int, tuple[int, int, int, int, int, int, tuple[int, ...]]] = {
    1: (16, 10, 1, 16, 0, 0, ()),
    2: (28, 16, 1, 28, 0, 0, (6, 18)),
    3: (44, 26, 1, 44, 0, 0, (6, 22)),
    4: (64, 18, 2, 32, 0, 0, (6, 26)),
    5: (86, 24, 2, 43, 0, 0, (6, 30)),
    6: (108, 16, 4, 27, 0, 0, (6, 34)),
    7: (124, 18, 4, 31, 0, 0, (6, 22, 38)),
    8: (154, 22, 2, 38, 2, 39, (6, 24, 42)),
}

_MASK_FUNCS = (
    lambda r, c: (r + c) % 2 == 0,
    lambda r, c: r % 2 == 0,
    lambda r, c: c % 3 == 0,
    lambda r, c: (r + c) % 3 == 0,
    lambda r, c: (r // 2 + c // 3) % 2 == 0,
    lambda r, c: ((r * c) % 2) + ((r * c) % 3) == 0,
    lambda r, c: (((r * c) % 2) + ((r * c) % 3)) % 2 == 0,
    lambda r, c: (((r + c) % 2) + ((r * c) % 3)) % 2 == 0,
)


def _select_version(payload_len: int) -> int:
    for ver in range(1, 9):
        total_data_cw = _VERSION_M_SPECS[ver][0]
        # Byte mode uses 4 mode bits + 8 count bits (V1..V9) = 12 overhead bits (~2 bytes)
        max_bytes = (total_data_cw * 8 - 12) // 8
        if payload_len <= max_bytes:
            return ver
    raise ValueError(f"Payload too large for QR Versions 1-8 EC-M ({payload_len} bytes)")


def _encode_data_codewords(payload: bytes, total_data_cw: int) -> list[int]:
    bits: list[int] = []

    def push_bits(val: int, count: int) -> None:
        for shift in range(count - 1, -1, -1):
            bits.append((val >> shift) & 1)

    push_bits(0b0100, 4)  # Byte mode
    push_bits(len(payload), 8)  # Character count (V1-V9)
    for b in payload:
        push_bits(b, 8)

    capacity_bits = total_data_cw * 8
    terminator_len = min(4, capacity_bits - len(bits))
    push_bits(0, terminator_len)
    while len(bits) % 8 != 0:
        bits.append(0)

    cw: list[int] = []
    for i in range(0, len(bits), 8):
        byte_val = 0
        for bit in bits[i : i + 8]:
            byte_val = (byte_val << 1) | bit
        cw.append(byte_val)

    pad_bytes = (0xEC, 0x11)
    idx = 0
    while len(cw) < total_data_cw:
        cw.append(pad_bytes[idx % 2])
        idx += 1
    return cw


def _interleave_blocks(data_cw: list[int], version: int) -> list[int]:
    _, ec_len, g1_cnt, g1_len, g2_cnt, g2_len, _ = _VERSION_M_SPECS[version]
    data_blocks: list[list[int]] = []
    ec_blocks: list[list[int]] = []
    pos = 0
    for count, block_len in ((g1_cnt, g1_len), (g2_cnt, g2_len)):
        for _ in range(count):
            blk = data_cw[pos : pos + block_len]
            pos += block_len
            data_blocks.append(blk)
            ec_blocks.append(_rs_remainder(blk, ec_len))

    out: list[int] = []
    max_data = max(len(b) for b in data_blocks)
    for i in range(max_data):
        for blk in data_blocks:
            if i < len(blk):
                out.append(blk[i])
    for i in range(ec_len):
        for blk in ec_blocks:
            out.append(blk[i])
    return out


def _format_bits(mask_id: int) -> int:
    # EC Level M = 00
    data = (0b00 << 3) | (mask_id & 0b111)
    rem = data << 10
    for shift in range(4, -1, -1):
        if rem & (1 << (shift + 10)):
            rem ^= 0x537 << shift
    return ((data << 10) | rem) ^ 0x5412


def _version_bits(version: int) -> int:
    rem = version << 12
    for shift in range(5, -1, -1):
        if rem & (1 << (shift + 12)):
            rem ^= 0x1F25 << shift
    return (version << 12) | rem


def _build_base_matrix(version: int) -> tuple[list[list[bool]], list[list[bool]]]:
    size = version * 4 + 17
    modules = [[False] * size for _ in range(size)]
    is_func = [[False] * size for _ in range(size)]

    def set_func(r: int, c: int, dark: bool) -> None:
        if 0 <= r < size and 0 <= c < size:
            modules[r][c] = dark
            is_func[r][c] = True

    def place_finder(top: int, left: int) -> None:
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = top + dr, left + dc
                if not (0 <= r < size and 0 <= c < size):
                    continue
                if dr in (-1, 7) or dc in (-1, 7):
                    set_func(r, c, False)
                elif dr in (0, 6) or dc in (0, 6) or (2 <= dr <= 4 and 2 <= dc <= 4):
                    set_func(r, c, True)
                else:
                    set_func(r, c, False)

    place_finder(0, 0)
    place_finder(0, size - 7)
    place_finder(size - 7, 0)

    align_coords = _VERSION_M_SPECS[version][6]
    for r_center in align_coords:
        for c_center in align_coords:
            # Skip overlap with the three finder patterns
            if (r_center <= 8 and c_center <= 8) or (r_center <= 8 and c_center >= size - 9) or (
                r_center >= size - 9 and c_center <= 8
            ):
                continue
            for dr in range(-2, 3):
                for dc in range(-2, 3):
                    dark = max(abs(dr), abs(dc)) != 1
                    set_func(r_center + dr, c_center + dc, dark)

    for i in range(8, size - 8):
        dark = i % 2 == 0
        set_func(6, i, dark)
        set_func(i, 6, dark)

    set_func(size - 8, 8, True)  # Dark module

    # Reserve format info cells
    for i in range(9):
        if i != 6:
            set_func(8, i, False)
            set_func(i, 8, False)
    for i in range(8):
        set_func(8, size - 1 - i, False)
        if i < 7:
            set_func(size - 1 - i, 8, False)

    if version >= 7:
        vbits = _version_bits(version)
        for i in range(18):
            bit = bool((vbits >> i) & 1)
            r = i // 3
            c = size - 11 + (i % 3)
            set_func(r, c, bit)
            set_func(c, r, bit)

    return modules, is_func


def _draw_format_bits(modules: list[list[bool]], mask_id: int) -> None:
    size = len(modules)
    fbits = _format_bits(mask_id)
    for i in range(15):
        bit = bool((fbits >> i) & 1)
        # Copy 1 around top-left finder (bits 14..8 along row 8 left, 7..0 up col 8)
        if i <= 5:
            modules[i][8] = bit
        elif i <= 7:
            modules[i + 1][8] = bit
        elif i == 8:
            modules[8][7] = bit
        else:
            modules[8][14 - i] = bit

        # Copy 2 split across bottom-left (14..8) and top-right (7..0)
        if i <= 7:
            modules[8][size - 1 - i] = bit
        else:
            modules[size - 1 - (14 - i)][8] = bit


def _place_codewords(
    modules: list[list[bool]],
    is_func: list[list[bool]],
    codewords: list[int],
) -> None:
    size = len(modules)
    bit_stream: list[bool] = []
    for cw in codewords:
        for shift in range(7, -1, -1):
            bit_stream.append(bool((cw >> shift) & 1))

    idx = 0
    upward = True
    col = size - 1
    while col > 0:
        if col == 6:
            col -= 1
        row_range = range(size - 1, -1, -1) if upward else range(size)
        for row in row_range:
            for dc in (0, -1):
                c = col + dc
                if not is_func[row][c]:
                    modules[row][c] = bit_stream[idx] if idx < len(bit_stream) else False
                    idx += 1
        col -= 2
        upward = not upward


def _penalty_score(modules: list[list[bool]]) -> int:
    size = len(modules)
    score = 0

    for line in modules:
        run_color = line[0]
        run_len = 1
        for cell in line[1:]:
            if cell == run_color:
                run_len += 1
            else:
                if run_len >= 5:
                    score += 3 + (run_len - 5)
                run_color = cell
                run_len = 1
        if run_len >= 5:
            score += 3 + (run_len - 5)

    for c in range(size):
        run_color = modules[0][c]
        run_len = 1
        for r in range(1, size):
            cell = modules[r][c]
            if cell == run_color:
                run_len += 1
            else:
                if run_len >= 5:
                    score += 3 + (run_len - 5)
                run_color = cell
                run_len = 1
        if run_len >= 5:
            score += 3 + (run_len - 5)

    for r in range(size - 1):
        for c in range(size - 1):
            v = modules[r][c]
            if v == modules[r][c + 1] == modules[r + 1][c] == modules[r + 1][c + 1]:
                score += 3

    dark_count = sum(1 for row in modules for cell in row if cell)
    percent = (dark_count * 100) // (size * size)
    score += (abs(percent - 50) // 5) * 10
    return score


def encode_qr_matrix(text: str) -> list[list[bool]]:
    """Encode text into a QR code boolean matrix (True = dark module)."""
    payload = text.encode("utf-8")
    version = _select_version(len(payload))
    total_data_cw = _VERSION_M_SPECS[version][0]
    data_cw = _encode_data_codewords(payload, total_data_cw)
    final_cw = _interleave_blocks(data_cw, version)

    base_modules, is_func = _build_base_matrix(version)
    _place_codewords(base_modules, is_func, final_cw)

    size = len(base_modules)
    best_score: int | None = None
    best_matrix: list[list[bool]] | None = None

    for mask_id, mask_fn in enumerate(_MASK_FUNCS):
        cand = [row[:] for row in base_modules]
        for r in range(size):
            for c in range(size):
                if not is_func[r][c] and mask_fn(r, c):
                    cand[r][c] = not cand[r][c]
        _draw_format_bits(cand, mask_id)
        score = _penalty_score(cand)
        if best_score is None or score < best_score:
            best_score = score
            best_matrix = cand

    assert best_matrix is not None
    return best_matrix
