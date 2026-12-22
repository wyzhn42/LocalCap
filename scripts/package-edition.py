#!/usr/bin/env python3
"""Add verified model ZIPs to a copy of the unsigned Android APK."""

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import zipfile


CATALOG = Path(__file__).resolve().parents[1] / 'speech-recognition/src/main/assets/model-packs.json'
ASSET_DIR = 'assets/bundled-models/'
RELEASE_ASSET_LIMIT = 2 * 1024 ** 3


def packs_for(edition, catalog):
    model_ids = {
        'Lite': (),
        'Standard': ('nemotron-en-v1',),
        'Large': ('nemotron-en-v1', 'whisper-en-v1', 'qwen3-llm-v1'),
    }
    by_id = {pack['id']: pack for pack in catalog}
    return [by_id[identifier] for identifier in model_ids[edition]]


def verified_archive(directory, pack):
    path = directory / f"LocalCap-model-{pack['id']}.zip"
    with path.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    expected = f'{digest}  {path.name}'
    if path.with_suffix('.zip.sha256').read_text(encoding='ascii').strip() != expected:
        raise ValueError(f'Incorrect model checksum: {path}')
    with zipfile.ZipFile(path) as archive:
        if archive.read('tonsentence-model.txt').decode('utf-8').strip() != pack['id']:
            raise ValueError(f'Incorrect model ID: {path}')
    return path


def package(base, directory, edition, output):
    if base.resolve() == output.resolve():
        raise ValueError('Output APK must differ from the source APK')
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
    model_zips = [verified_archive(directory, pack) for pack in packs_for(edition, catalog)]
    temporary = output.with_suffix('.apk.tmp')
    try:
        shutil.copyfile(base, temporary)
        with zipfile.ZipFile(temporary, 'a', compression=zipfile.ZIP_STORED, allowZip64=False) as apk:
            if any(name.startswith(ASSET_DIR) for name in apk.namelist()):
                raise ValueError(f'Source APK already contains model bundles: {base}')
            for path in model_zips:
                apk.write(path, ASSET_DIR + path.name)
        if temporary.stat().st_size >= RELEASE_ASSET_LIMIT:
            raise ValueError(f'{edition} APK exceeds the size limit for a Release asset')
        temporary.replace(output)
    finally:
        temporary.unlink(missing_ok=True)
    print(f'{edition}: {", ".join(path.name for path in model_zips) or "no bundled models"}', flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('base', type=Path)
    parser.add_argument('models', type=Path)
    parser.add_argument('edition', choices=('Lite', 'Standard', 'Large'))
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    package(args.base, args.models, args.edition, args.output)


if __name__ == '__main__':
    main()
