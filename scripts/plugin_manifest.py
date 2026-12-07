"""Canonical TonSentence plugin version and manifest encoding."""

import re


VERSION_PATTERN = r'(?:0|[1-9][0-9]{0,8})\.(?:0|[1-9][0-9]{0,8})\.(?:0|[1-9][0-9]{0,8})'
PLUGIN_ID = r'[a-z0-9][a-z0-9-]{0,62}'
ID_ENTRY = 'tonsentence-model.txt'
MANIFEST_ENTRY = 'tonsentence-plugin.properties'


def plugin_version(pack):
    version = pack.get('version')
    if not isinstance(version, str) or not re.fullmatch(VERSION_PATTERN, version):
        raise ValueError(f"Invalid plugin version for {pack.get('id')!r}: {version!r}")
    return version


def manifest_bytes(pack):
    identifier = pack.get('id')
    if not isinstance(identifier, str) or not re.fullmatch(PLUGIN_ID, identifier):
        raise ValueError(f'Invalid plugin ID: {identifier!r}')
    version = plugin_version(pack)
    properties = [('id', identifier), ('kind', pack['kind']), ('engine', pack['engine']),
                  ('apiVersion', pack['apiVersion']), ('version', version)]
    if any(not re.fullmatch(r'[a-zA-Z0-9.-]+', str(value)) for _, value in properties):
        raise ValueError(f'Invalid plugin properties: {identifier}')
    return ''.join(f'{key}={value}\n' for key, value in properties).encode('utf-8')
