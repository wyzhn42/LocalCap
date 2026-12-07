"""Smoke-test the actual release metadata generator with small synthetic assets."""

import hashlib
import importlib.util
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch


SPEC = importlib.util.spec_from_file_location('release_assets', Path(__file__).with_name('release-assets.py'))
release_assets = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release_assets)


class ReleaseAssetsTest(unittest.TestCase):
    TAG = 'v9.8.7'
    REPO = 'example/TonSentence-Subtitle'

    def setUp(self):
        workspace = TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        root = Path(workspace.name)
        self.dist = root / 'dist'
        self.dist.mkdir()
        self.notes = root / 'notes.md'
        self.uploads = root / 'assets.txt'
        notes_input = patch.object(release_assets, 'RELEASE_NOTES', root)
        notes_input.start()
        self.addCleanup(notes_input.stop)
        self.changelog = root / f'{self.TAG}.md'
        self.changelog.write_text('- 第一项修复。\n- 第二项修复。\n', encoding='utf-8')
        catalog = json.loads(release_assets.CATALOG.read_text(encoding='utf-8'))
        self.names = [f'TonSentence-{self.TAG}-{edition}.apk' for edition in release_assets.EDITIONS]
        self.names.extend(f"TonSentence-model-{plugin['id']}.zip" for plugin in catalog)
        self.digest = hashlib.sha256(b'fake asset').hexdigest()
        for name in self.names:
            (self.dist / name).write_bytes(b'fake asset')
            (self.dist / f'{name}.sha256').write_text(f'{self.digest}  {name}\n', encoding='ascii')

    def prepare(self):
        release_assets.prepare(self.dist, self.TAG, self.REPO, self.notes, self.uploads)

    def test_changelog_first_then_download_table_and_checksums(self):
        self.prepare()
        notes = self.notes.read_text(encoding='utf-8')
        self.assertTrue(notes.startswith(
            '## 更新日志\n\n- 第一项修复。\n- 第二项修复。\n\n## 下载\n\n| 类型 | 名称 | 大小 | 说明 | 下载 |\n'))
        self.assertNotIn('任选一个', notes)
        self.assertEqual(self.uploads.read_text(encoding='ascii').splitlines(), self.names)
        for name in self.names:
            self.assertIn(f'https://github.com/{self.REPO}/releases/download/{self.TAG}/{name}', notes)
            self.assertIn(f'{self.digest}  {name}', notes)
        self.assertLess(notes.rindex('[下载]'), notes.index('<summary>SHA-256'))

    def test_requires_a_versioned_changelog(self):
        self.changelog.unlink()
        with self.assertRaises(FileNotFoundError):
            self.prepare()
        for malformed in ('', '## 插入额外标题\n- 修复。\n', '- 修复。\n\n- 新功能。\n'):
            self.changelog.write_text(malformed, encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'bullets'):
                self.prepare()
        self.assertFalse(self.notes.exists())
        self.assertFalse(self.uploads.exists())

    def test_corrupt_assets_cannot_produce_release_metadata(self):
        (self.dist / self.names[0]).write_bytes(b'changed asset')
        with self.assertRaisesRegex(ValueError, 'Checksum mismatch'):
            self.prepare()
        self.assertFalse(self.notes.exists())
        self.assertFalse(self.uploads.exists())


if __name__ == '__main__':
    unittest.main()
