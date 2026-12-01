import struct


def read_vlq(data, pos):
    value = 0
    while True:
        byte = data[pos]
        pos += 1
        value = (value << 7) | (byte & 0x7F)
        if not byte & 0x80:
            return value, pos


def parse(path):
    """Returns (notes, tempos, ticks_per_quarter). A note is (start_tick, end_tick, pitch, velocity, track)."""
    data = open(path, 'rb').read()
    assert data[:4] == b'MThd', 'not a MIDI file'
    _, header_length = data[4:8], struct.unpack('>I', data[4:8])[0]
    fmt, track_count, division = struct.unpack('>HHH', data[8:14])
    assert not division & 0x8000, 'SMPTE time division is not supported'
    pos = 8 + header_length
    notes, tempos = [], []
    for track in range(track_count):
        assert data[pos:pos + 4] == b'MTrk'
        length = struct.unpack('>I', data[pos + 4:pos + 8])[0]
        pos += 8
        end = pos + length
        tick, status, active = 0, 0, {}
        while pos < end:
            delta, pos = read_vlq(data, pos)
            tick += delta
            byte = data[pos]
            if byte == 0xFF:
                kind = data[pos + 1]
                size, body = read_vlq(data, pos + 2)
                if kind == 0x51:
                    tempos.append((tick, int.from_bytes(data[body:body + 3], 'big')))
                pos = body + size
                continue
            if byte in (0xF0, 0xF7):
                size, body = read_vlq(data, pos + 1)
                pos = body + size
                continue
            if byte & 0x80:
                status = byte
                pos += 1
            kind = status & 0xF0
            if kind in (0xC0, 0xD0):
                pos += 1
                continue
            first, second = data[pos], data[pos + 1]
            pos += 2
            if kind == 0x90 and second > 0:
                active.setdefault((status & 0x0F, first), []).append((tick, second))
            elif kind == 0x80 or (kind == 0x90 and second == 0):
                stack = active.get((status & 0x0F, first))
                if stack:
                    start, velocity = stack.pop(0)
                    notes.append((start, tick, first, velocity, track))
        pos = end
    notes.sort()
    return notes, sorted(tempos), division


def to_seconds(tick, tempos, division):
    seconds, last_tick, microseconds = 0.0, 0, 500000
    for change_tick, change in tempos:
        if change_tick >= tick:
            break
        seconds += (change_tick - last_tick) * microseconds / 1e6 / division
        last_tick, microseconds = change_tick, change
    return seconds + (tick - last_tick) * microseconds / 1e6 / division
