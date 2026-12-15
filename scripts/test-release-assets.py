"""Smoke-test the actual release metadata generator with small synthetic assets."""

import hashlib
import importlib.util
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile


SPEC = importlib.util.spec_from_file_location('release_assets', Path(__file__).with_name('release-assets.py'))
release_assets = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release_assets)
PACK_SPEC = importlib.util.spec_from_file_location('package_models', Path(__file__).with_name('package-models.py'))
package_models = importlib.util.module_from_spec(PACK_SPEC)
PACK_SPEC.loader.exec_module(package_models)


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
        self.changelog.write_text('- Fix first issue\n- Fix second issue\n- 修复 第一项问题\n- 修复 第二项问题\n', encoding='utf-8')
        catalog = json.loads(release_assets.CATALOG.read_text(encoding='utf-8'))
        self.plugins = [{**plugin, 'version': f'1.0.{idx}', 'assets': []}
                        for idx, plugin in enumerate(catalog)]
        catalog_input = root / 'catalog.json'
        catalog_input.write_text(json.dumps(self.plugins), encoding='utf-8')
        catalog_patch = patch.object(release_assets, 'CATALOG', catalog_input)
        catalog_patch.start()
        self.addCleanup(catalog_patch.stop)
        self.names = [f'TonSentence-{self.TAG}-{edition}.apk' for edition in release_assets.EDITIONS]
        for name in self.names:
            (self.dist / name).write_bytes(b'fake asset')
            self.write_checksum(name)
        for plugin in self.plugins:
            package_models.package(plugin, self.dist, root, None)
            self.names.append(f"TonSentence-model-{plugin['id']}.zip")

    def write_checksum(self, name):
        digest = hashlib.sha256((self.dist / name).read_bytes()).hexdigest()
        (self.dist / f'{name}.sha256').write_text(f'{digest}  {name}\n', encoding='ascii')

    def prepare(self):
        release_assets.prepare(self.dist, self.TAG, self.REPO, self.notes, self.uploads)

    def test_changelog_first_then_download_table_and_checksums(self):
        self.prepare()
        notes = self.notes.read_text(encoding='utf-8')
        self.assertTrue(notes.startswith(
            "## What's Changed\n\n- Fix first issue\n- Fix second issue\n\n"
            "<details>\n<summary>中文更新日志</summary>\n\n- 修复 第一项问题\n- 修复 第二项问题\n\n</details>\n\n"
            "## Downloads\n\n| Type | Name | Version | Size | Description | Download |\n"))
        self.assertEqual(self.uploads.read_text(encoding='ascii').splitlines(), self.names)
        for name in self.names:
            self.assertIn(f'https://github.com/{self.REPO}/releases/download/{self.TAG}/{name}', notes)
            self.assertIn((self.dist / f'{name}.sha256').read_text(encoding='ascii').strip(), notes)
        for plugin in self.plugins:
            self.assertIn(f"| Plugin | {plugin['name']} | {plugin['version']} |", notes)
        self.assertIn('| APK | Standard | 9.8.7 |', notes)
        self.assertLess(notes.rindex('[Download]'), notes.index('<summary>SHA-256'))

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

    def test_valid_checksum_does_not_allow_wrong_plugin_version(self):
        plugin = self.plugins[0]
        name = f"TonSentence-model-{plugin['id']}.zip"
        with ZipFile(self.dist / name, 'w') as bad:
            bad.writestr(release_assets.ID_ENTRY, plugin['id'] + '\n')
            bad.writestr(release_assets.MANIFEST_ENTRY,
                         release_assets.manifest_bytes({**plugin, 'version': '2.0.0'}))
        self.write_checksum(name)
        with self.assertRaisesRegex(ValueError, 'Plugin manifest mismatch'):
            self.prepare()
        self.assertFalse(self.notes.exists())

    def test_validates_semantic_version_before_packaging(self):
        for bad in (None, '01.0.0', '1.0', 'v1.0.0', '1.0.0/'):
            with self.assertRaisesRegex(ValueError, 'Invalid plugin version'):
                package_models.package({**self.plugins[0], 'version': bad}, self.dist, self.dist, None)

    def test_corrupt_assets_cannot_produce_release_metadata(self):
        (self.dist / self.names[0]).write_bytes(b'changed asset')
        with self.assertRaisesRegex(ValueError, 'Checksum mismatch'):
            self.prepare()
        self.assertFalse(self.notes.exists())
        self.assertFalse(self.uploads.exists())


if __name__ == '__main__':
    unittest.main()
