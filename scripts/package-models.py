#!/usr/bin/env python3
"""Build the manually importable model ZIPs listed in the application catalog."""

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import time
import urllib.request
import zipfile


ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / 'speech-recognition/src/main/assets/model-packs.json'


def checksum(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def verified_file(path, asset):
    return path.is_file() and path.stat().st_size == asset['bytes'] and checksum(path) == asset['sha256']


def model_file(asset, cache, local):
    if local:
        path = local / asset['path']
        if not verified_file(path, asset):
            raise ValueError(f"Incorrect local model file: {path}")
        return path
    path = cache / asset['sha256']
    if verified_file(path, asset):
        return path
    temporary = path.with_suffix('.download')
    for attempt in range(3):
        try:
            with urllib.request.urlopen(asset['url'] + '?download=true', timeout=90) as response:
                with temporary.open('wb') as output:
                    shutil.copyfileobj(response, output, length=1024 * 1024)
            if not verified_file(temporary, asset):
                raise ValueError(f"Unexpected checksum for {asset['path']}")
            temporary.replace(path)
            return path
        except (OSError, ValueError):
            temporary.unlink(missing_ok=True)
            if attempt == 2:
                raise
            time.sleep(2 ** attempt)
    raise AssertionError('Download retry loop did not return')


def package(pack, output, cache, local):
    path = output / f"TonSentence-model-{pack['id']}.zip"
    temporary = path.with_suffix('.zip.tmp')
    try:
        with zipfile.ZipFile(temporary, 'w', compression=zipfile.ZIP_STORED) as archive:
            archive.writestr('tonsentence-model.txt', pack['id'] + '\n')
            archive.writestr('tonsentence-plugin.properties',
                             f"id={pack['id']}\nkind={pack['kind']}\n"
                             f"engine={pack['engine']}\napiVersion={pack['apiVersion']}\n")
            for asset in pack['assets']:
                archive.write(model_file(asset, cache, local), asset['path'])
            archive.write(ROOT / pack['license'], 'MODEL-LICENSE.txt')
            if 'notice' in pack:
                archive.write(ROOT / pack['notice'], 'NOTICE.txt')
        temporary.replace(path)
    finally:
        temporary.unlink(missing_ok=True)
    path.with_suffix('.zip.sha256').write_text(f'{checksum(path)}  {path.name}\n', encoding='ascii')
    print(f'{path.name}: {path.stat().st_size:,} bytes', flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('out', type=Path)
    parser.add_argument('--cache', type=Path, required=True)
    parser.add_argument('--local-models', type=Path, help='Read and verify these local model files')
    parser.add_argument('--pack', action='append', help='Build only these pack IDs')
    args = parser.parse_args()
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
    if args.pack and not set(args.pack) <= {pack['id'] for pack in catalog}:
        parser.error('Unknown model pack ID')
    args.out.mkdir(parents=True, exist_ok=True)
    args.cache.mkdir(parents=True, exist_ok=True)
    for pack in catalog:
        if not args.pack or pack['id'] in args.pack:
            package(pack, args.out, args.cache, args.local_models)


if __name__ == '__main__':
    main()
