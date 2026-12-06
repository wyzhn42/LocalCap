#!/usr/bin/env python3
"""Verify release files and build a download table without uploading checksum sidecars."""

import argparse
import hashlib
import json
from pathlib import Path
import re
from urllib.parse import quote


CATALOG = Path(__file__).resolve().parents[1] / 'speech-recognition/src/main/assets/model-packs.json'
TAG_PATTERN = r'v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)'
REPO_PATTERN = r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+'
PLUGIN_ID = r'[a-z0-9][a-z0-9-]*'
EDITIONS = {
    'Lite': '无内置模型，可自行安装所需插件',
    'Standard': '内置默认的 Nemotron 英语模型',
    'Large': '内置 Nemotron 和 Whisper，不内置 Qwen',
}
PLUGIN_DETAILS = {
    'nemotron-en-v1': '默认英语识别，流式输出大小写和标点',
    'whisper-en-v1': '轻量英语识别，使用 Whisper 校正句尾',
    'qwen-asr-v1': '较大的识别插件，使用 Qwen 校正定稿',
}


def table_text(value):
    return ' '.join(value.split()).replace('|', r'\|')


def expected_assets(tag, catalog):
    result = [
        (f'TonSentence-{tag}-{edition}.apk', '安装包', edition, description)
        for edition, description in EDITIONS.items()
    ]
    ids = set()
    for plugin in catalog:
        identifier = plugin['id']
        if not re.fullmatch(PLUGIN_ID, identifier) or identifier in ids:
            raise ValueError(f'Invalid or duplicate plugin ID: {identifier!r}')
        ids.add(identifier)
        filename = f'TonSentence-model-{identifier}.zip'
        description = plugin.get('releaseDescription') or PLUGIN_DETAILS.get(identifier, '从应用的插件页导入')
        result.append((filename, '插件', table_text(plugin['name']), table_text(description)))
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


def prepare(directory, tag, repository, notes, upload_list):
    if not re.fullmatch(TAG_PATTERN, tag) or not re.fullmatch(REPO_PATTERN, repository):
        raise ValueError('Invalid release tag or repository')
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
    names = expected_assets(tag, catalog)
    checksums = verify(directory, names)
    lines = [
        '## 下载',
        '',
        '任选一个 APK 安装，要求 Android 10 或更新版本。模型插件可在应用内导入。覆盖更新请使用同一正式签名的 APK。',
        '',
        '| 类型 | 名称 | 大小 | 说明 | 下载 |',
        '| --- | --- | ---: | --- | --- |',
    ]
    base = f'https://github.com/{repository}/releases/download/{quote(tag, safe="")}'
    for name, group, label, description in names:
        size, _ = checksums[name]
        url = f'{base}/{quote(name, safe="")}'
        lines.append(f'| {group} | {label} | {size / 2**20:.1f} MiB | {description} | [下载]({url}) |')
    lines.extend(['', '<details>', '<summary>SHA-256 校验值</summary>', '', '~~~text'])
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
