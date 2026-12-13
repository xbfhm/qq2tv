import struct, zlib, math

S = 144
BG = (30, 111, 255)
FG = (255, 255, 255)
R = 30

def inside_round_rect(x, y):
    if x < R and y < R:
        return (x - R) ** 2 + (y - R) ** 2 <= R * R
    if x > S - 1 - R and y < R:
        return (x - (S - 1 - R)) ** 2 + (y - R) ** 2 <= R * R
    if x < R and y > S - 1 - R:
        return (x - R) ** 2 + (y - (S - 1 - R)) ** 2 <= R * R
    if x > S - 1 - R and y > S - 1 - R:
        return (x - (S - 1 - R)) ** 2 + (y - (S - 1 - R)) ** 2 <= R * R
    return True

def in_bubble(x, y):
    # speech bubble body
    cx, cy, rx, ry = 72, 62, 40, 29
    if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1.0:
        return True
    # tail
    if 44 <= y <= 100:
        # triangle from (52,84) to (72,84) to (50,104)
        if y >= 84:
            t = (y - 84) / 20.0
            left = 52 - 2 * t
            right = 72 - 22 * t
            if left - 8 <= x <= right + 2:
                return True
    return False

# dots inside bubble (dark)
def in_dot(x, y):
    for dx in (-18, 0, 18):
        if (x - (72 + dx)) ** 2 + (y - 62) ** 2 <= 5 ** 2:
            return True
    return False

rows = []
for y in range(S):
    row = bytearray()
    row.append(0)  # filter type 0
    for x in range(S):
        if not inside_round_rect(x, y):
            px = (0, 0, 0, 0)
        elif in_bubble(x, y):
            if in_dot(x, y):
                px = (30, 111, 255, 255)
            else:
                px = (255, 255, 255, 255)
        else:
            px = (30, 111, 255, 255)
        row += bytes(px)
    rows.append(bytes(row))

raw = b''.join(rows)

def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)

png = b'\x89PNG\r\n\x1a\n'
png += chunk(b'IHDR', struct.pack('>IIBBBBB', S, S, 8, 6, 0, 0, 0))
png += chunk(b'IDAT', zlib.compress(raw, 9))
png += chunk(b'IEND', b'')

for p in ('tv/src/main/res/mipmap-xhdpi/ic_launcher.png', 'phone/src/main/res/mipmap-xhdpi/ic_launcher.png'):
    with open(p, 'wb') as f:
        f.write(png)
print('ok', len(png))
