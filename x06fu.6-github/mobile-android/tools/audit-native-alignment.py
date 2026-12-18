"""Inspect actual ELF LOAD segments and uncompressed APK entry offsets."""
import json, pathlib, struct, sys, zipfile

def inspect(data):
    if data[:4] != b'\x7fELF':
        raise ValueError('Not ELF')
    endian = '<' if data[5] == 1 else '>'
    wide = data[4] == 2
    phoff = struct.unpack_from(endian + ('Q' if wide else 'I'), data, 32 if wide else 28)[0]
    size, count = struct.unpack_from(endian + 'HH', data, 54 if wide else 42)
    loads = []
    for i in range(count):
        fields = struct.unpack_from(endian + ('IIQQQQQQ' if wide else 'IIIIIIII'), data, phoff+i*size)
        if fields[0] == 1:
            offset, address, alignment = (fields[2], fields[3], fields[7]) if wide else (fields[1], fields[2], fields[7])
            loads.append({'offset': offset, 'address': address, 'alignment': alignment,
                          'compatible': alignment >= 16384 and offset % 16384 == address % 16384})
    return {'loads': loads, 'elf_16k': bool(loads) and all(x['compatible'] for x in loads)}

rows = []
arguments = sys.argv[1:]
output = None
if '--output' in arguments:
    index = arguments.index('--output')
    output = pathlib.Path(arguments[index+1])
    del arguments[index:index+2]
check = '--check' in arguments
arguments = [arg for arg in arguments if arg != '--check']
for arg in arguments:
    path = pathlib.Path(arg)
    if path.suffix == '.apk':
        raw = path.read_bytes()
        with zipfile.ZipFile(path) as apk:
            for entry in apk.infolist():
                if not entry.filename.endswith('.so'): continue
                row = inspect(apk.read(entry))
                name_len, extra_len = struct.unpack_from('<HH', raw, entry.header_offset+26)
                offset = entry.header_offset+30+name_len+extra_len
                row.update(source=arg, name=entry.filename, zip_offset=offset,
                           zip_16k=entry.compress_type != zipfile.ZIP_STORED or offset % 16384 == 0)
                rows.append(row)
    else:
        rows.append(dict(inspect(path.read_bytes()), source=arg, name=path.name))
serialized = json.dumps(rows, indent=2)
if output:
    output.write_text(serialized, encoding='utf-8')
else:
    print(serialized)
if check and any(not row['elf_16k'] or not row.get('zip_16k', True) for row in rows):
    sys.exit(1)
