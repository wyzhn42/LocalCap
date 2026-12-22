#!/usr/bin/env python3
"""Verify release files and build a download table without uploading checksum sidecars."""

import argparse
import hashlib
import json
from pathlib import Path
import re
from urllib.parse import quote
from zipfile import BadZipFile, ZipFile

from plugin_manifest import ID_ENTRY, MANIFEST_ENTRY, PLUGIN_ID, manifest_bytes, plugin_version


ROOT = Path(__file__).resolve().parents[1]
RELEASE_NOTES = ROOT / 'docs/release-notes'
CATALOG = ROOT / 'speech-recognition/src/main/assets/model-packs.json'
TAG_PATTERN = r'v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)(?:(?:a|b|rc)[1-9][0-9]*)?'
REPO_PATTERN = r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+'
EDITIONS = {
    'Lite': 'No bundled models; suitable for updating',
    'Standard': 'Includes default Nemotron English model',
    'Large': 'Includes Nemotron, Whisper, and Qwen3 0.6B models',
}
PLUGIN_DETAILS = {
    'nemotron-en-v1': 'Default English real-time recognition with punctuation and capitalization',
    'whisper-en-v1': 'Lightweight English recognition with sentence-level Whisper refinement',
    'qwen-asr-v1': 'Multilingual recognition with automatic language detection',
    'qwen3-llm-v1': 'Optional AI model for fixing subtitle typos, punctuation, and wording',
}


def table_text(value):
    return ' '.join(value.split()).replace('|', r'\|')


def expected_assets(tag, catalog):
    result = [
        (f'LocalCap-{tag}-{edition}.apk', 'APK', edition, tag[1:], description)
        for edition, description in EDITIONS.items()
    ]
    ids = set()
    for plugin in catalog:
        identifier = plugin['id']
        if not re.fullmatch(PLUGIN_ID, identifier) or identifier in ids:
            raise ValueError(f'Invalid or duplicate plugin ID: {identifier!r}')
        ids.add(identifier)
        filename = f'LocalCap-model-{identifier}.zip'
        description = plugin.get('releaseDescription') or PLUGIN_DETAILS.get(identifier, 'Import from the Plugins tab')
        result.append((filename, 'Plugin', table_text(plugin['name']), plugin_version(plugin), table_text(description)))
    return result


def verify(directory, names):
    expected = {name for name, *_ in names}
    actual = {path.name for path in directory.iterdir() if path.suffix in ('.apk', '.zip')}
    if actual != expected:
        raise ValueError(f'Release asset mismatch; missing={sorted(expected - actual)}, unexpected={sorted(actual - expected)}')
    checksums = {}
    for name, *_ in names:
        path = directory / name
        size = path.stat().st_size
        if not 0 < size < 2 ** 31:
            raise ValueError(f'Empty or oversized release asset: {name}')
        with path.open('rb') as file:
            digest = hashlib.file_digest(file, 'sha256').hexdigest()
        recorded = path.with_suffix(path.suffix + '.sha256').read_text(encoding='ascii').strip()
        if recorded != f'{digest}  {name}':
            raise ValueError(f'Checksum mismatch: {name}')
        checksums[name] = size, digest
    return checksums


def verify_plugin_manifests(directory, catalog):
    for plugin in catalog:
        identifier = plugin['id']
        path = directory / f'LocalCap-model-{identifier}.zip'
        expected = {ID_ENTRY: (identifier + '\n').encode('ascii'), MANIFEST_ENTRY: manifest_bytes(plugin)}
        try:
            with ZipFile(path) as archive:
                members = archive.namelist()
                if not members or members[0] != ID_ENTRY:
                    raise ValueError(f'Invalid plugin ID marker: {path.name}')
                for entry, content in expected.items():
                    if (members.count(entry) != 1 or archive.getinfo(entry).file_size != len(content)
                            or archive.read(entry) != content):
                        raise ValueError(f'Plugin manifest mismatch: {path.name} ({entry})')
        except (BadZipFile, KeyError) as error:
            raise ValueError(f'Invalid plugin archive: {path.name}') from error


def read_changelog(tag):
    path = RELEASE_NOTES / f'{tag}.md'
    lines = path.read_text(encoding='utf-8').strip().splitlines()
    if not lines or any(not line.startswith('- ') or not line[2:].strip() for line in lines):
        raise ValueError(f'Write one or more "- " bullets, without headings, in {path}')
    return lines


def prepare(directory, tag, repository, notes, upload_list):
    if not re.fullmatch(TAG_PATTERN, tag) or not re.fullmatch(REPO_PATTERN, repository):
        raise ValueError('Invalid release tag or repository')
    changelog = read_changelog(tag)
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
    names = expected_assets(tag, catalog)
    checksums = verify(directory, names)
    verify_plugin_manifests(directory, catalog)
    lines = [
        "## What's Changed",
        '',
        *changelog,
        '',
        '## Downloads',
        '',
        '| Type | Name | Version | Size | Description | Download |',
        '| --- | --- | --- | ---: | --- | --- |',
    ]
    base = f'https://github.com/{repository}/releases/download/{quote(tag, safe="")}'
    for name, group, label, version, description in names:
        size, _ = checksums[name]
        url = f'{base}/{quote(name, safe="")}'
        lines.append(f'| {group} | {label} | {version} | {size / 2**20:.1f} MiB | {description} | [Download]({url}) |')
    lines.extend(['', '<details>', '<summary>SHA-256 Checksums</summary>', '', '~~~text'])
    lines.extend(f'{checksums[name][1]}  {name}' for name, *_ in names)
    lines.extend(['~~~', '', '</details>', ''])
    notes.write_text('\n'.join(lines) + '\n', encoding='utf-8')
    upload_list.write_text(''.join(f'{name}\n' for name, *_ in names), encoding='ascii')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('tag')
    parser.add_argument('repository')
    parser.add_argument('notes', type=Path)
    parser.add_argument('upload_list', type=Path)
    args = parser.parse_args()
    try:
        prepare(args.directory, args.tag, args.repository, args.notes, args.upload_list)
    except (OSError, ValueError) as error:
        parser.exit(2, f'{error}\n')


if __name__ == '__main__':
    main()
