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
TAG_PATTERN = r'v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)'
REPO_PATTERN = r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+'
EDITIONS = {
    'Lite': 'No bundled model',
    'Standard': 'Bundled default Nemotron English model',
    'Large': 'Bundled Nemotron and Whisper models',
}
PLUGIN_DETAILS = {
    'nemotron-en-v1': 'Default English streaming ASR with punctuation and casing',
    'whisper-en-v1': 'Lightweight English ASR with Whisper rescoring',
    'qwen-asr-v1': 'Multilingual ASR with automatic language detection',
    'qwen3-llm-v1': 'Offline GGUF Q4_K_M model for subtitle post-processing (~378 MB)',
}
CJK_PATTERN = re.compile(r'[\u4e00-\u9fff]')


def table_text(value):
    return ' '.join(value.split()).replace('|', r'\|')


def expected_assets(tag, catalog):
    result = [
        (f'TonSentence-{tag}-{edition}.apk', 'APK', edition, tag[1:], description)
        for edition, description in EDITIONS.items()
    ]
    ids = set()
    for plugin in catalog:
        identifier = plugin['id']
        if not re.fullmatch(PLUGIN_ID, identifier) or identifier in ids:
            raise ValueError(f'Invalid or duplicate plugin ID: {identifier!r}')
        ids.add(identifier)
        filename = f'TonSentence-model-{identifier}.zip'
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
        path = directory / f'TonSentence-model-{identifier}.zip'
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


def split_bilingual_changelog(lines):
    en_lines = [line for line in lines if not CJK_PATTERN.search(line)]
    zh_lines = [line for line in lines if CJK_PATTERN.search(line)]
    return en_lines, zh_lines


def prepare(directory, tag, repository, notes, upload_list):
    if not re.fullmatch(TAG_PATTERN, tag) or not re.fullmatch(REPO_PATTERN, repository):
        raise ValueError('Invalid release tag or repository')
    changelog = read_changelog(tag)
    en_lines, zh_lines = split_bilingual_changelog(changelog)
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
    names = expected_assets(tag, catalog)
    checksums = verify(directory, names)
    verify_plugin_manifests(directory, catalog)
    lines = ["## What's Changed", '']
    if en_lines:
        lines.extend(en_lines)
    else:
        lines.extend(zh_lines)
    if en_lines and zh_lines:
        lines.extend(['', '<details>', '<summary>中文更新日志</summary>', '', *zh_lines, '', '</details>'])
    lines.extend([
        '',
        '## Downloads',
        '',
        '| Type | Name | Version | Size | Description | Download |',
        '| --- | --- | --- | ---: | --- | --- |',
    ])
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
