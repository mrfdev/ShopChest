#!/usr/bin/env python3
"""Read-only check for the latest Paper 26.4.1 BETA build: 0 reviewed, 2 review needed, 1 error."""
import argparse
from datetime import datetime, timezone
from http.client import HTTPException
import json
from pathlib import Path
import re
import sys
from urllib.error import URLError
from urllib.request import Request, urlopen


# Advancing Minecraft families requires a separate compatibility review and code change.
SUPPORTED_VERSION = '26.4.1'
BUILDS_URL = f'https://fill.papermc.io/v3/projects/paper/versions/{SUPPORTED_VERSION}/builds'
USER_AGENT = 'ShopChest-Paper-Stable-Check/1.0 (https://github.com/mrfdev/ShopChest)'
PROPERTY_KEYS = ('Version', 'Build', 'Channel', 'ApiVersion', 'Sha256')
# https://github.com/PaperMC/fill-gradle/blob/main/src/main/java/io/papermc/fill/model/BuildChannel.java
KNOWN_CHANNELS = {'ALPHA', 'BETA', 'STABLE', 'RECOMMENDED'}


class CheckError(Exception):
    pass


class ArgumentParser(argparse.ArgumentParser):
    def error(self, message):
        raise CheckError(message)


def require(condition, message):
    if not condition:
        raise CheckError(message)


def valid_sha(value):
    return isinstance(value, str) and re.fullmatch(r'[0-9a-f]{64}', value) is not None


def api_version(build):
    return f'{SUPPORTED_VERSION}.build.{build}-beta'


def read_pinned(path):
    properties = {}
    for line in path.read_text(encoding='utf-8').splitlines():
        line = line.strip()
        if not line or line.startswith(('#', '!')):
            continue
        key, separator, value = line.partition('=')
        key = key.strip()
        if key not in {'shopchestPaper' + suffix for suffix in PROPERTY_KEYS}:
            continue
        require(separator and key not in properties, f'Malformed or duplicate property: {key}')
        properties[key] = value.strip()
    missing = ['shopchestPaper' + key for key in PROPERTY_KEYS
               if 'shopchestPaper' + key not in properties]
    require(not missing, f'Missing required properties: {", ".join(missing)}')
    version = properties['shopchestPaperVersion']
    require(version == SUPPORTED_VERSION,
            f'Unsupported Paper family {version!r}; this checker only supports {SUPPORTED_VERSION}. '
            'A different family requires a separate compatibility review and implementation.')
    build = properties['shopchestPaperBuild']
    require(re.fullmatch(r'[1-9][0-9]*', build), 'Pinned Paper build must be a positive integer.')
    build = int(build)
    require(properties['shopchestPaperChannel'] == 'BETA', 'Pinned Paper channel must be BETA.')
    require(properties['shopchestPaperApiVersion'] == api_version(build),
            f'Pinned Paper API must be {api_version(build)}.')
    checksum = properties['shopchestPaperSha256']
    require(valid_sha(checksum), 'Pinned Paper SHA-256 must contain 64 lowercase hexadecimal characters.')
    return {'version': version, 'build': build, 'channel': 'BETA',
            'api': api_version(build), 'sha256': checksum}


def fetch_builds():
    request = Request(BUILDS_URL, headers={
        'User-Agent': USER_AGENT,
        'Accept': 'application/json',
        'Cache-Control': 'no-cache, no-store, max-age=0',
        'Pragma': 'no-cache',
    })
    try:
        with urlopen(request, timeout=30) as response:
            payload = response.read(4 * 1024 * 1024 + 1)
        require(len(payload) <= 4 * 1024 * 1024, 'Fill metadata exceeds the 4 MiB limit.')
        return json.loads(payload)
    except (URLError, OSError, HTTPException) as error:
        raise CheckError(f'Cannot freshly check official Paper metadata at {BUILDS_URL}: {error}') from error
    except (ValueError, UnicodeError) as error:
        raise CheckError(f'Official Paper metadata is not valid JSON: {error}') from error


def reviewed_builds(records):
    require(isinstance(records, list), 'Malformed Fill metadata: expected a list of builds.')
    reviewed = {}
    seen = set()
    for record in records:
        require(isinstance(record, dict), 'Malformed Fill build record: expected an object.')
        version = record.get('version', SUPPORTED_VERSION)
        if isinstance(version, dict):
            version = version.get('id')
        require(version == SUPPORTED_VERSION,
                f'Fill returned another or malformed Paper family: {version!r}.')
        build = record.get('id')
        require(type(build) is int and build > 0, 'Malformed Fill build id: expected a positive integer.')
        require(build not in seen, f'Duplicate Fill record for Paper build {build}.')
        seen.add(build)
        channel = record.get('channel')
        require(isinstance(channel, str) and channel in KNOWN_CHANNELS,
                f'Unknown or malformed channel for Paper build {build}: {channel!r}.')
        if channel != 'BETA':
            continue
        downloads = record.get('downloads')
        download = downloads.get('server:default') if isinstance(downloads, dict) else None
        require(isinstance(download, dict), f'Missing server download for BETA build {build}.')
        checksums = download.get('checksums')
        checksum = checksums.get('sha256') if isinstance(checksums, dict) else None
        require(valid_sha(checksum), f'Malformed SHA-256 for BETA build {build}.')
        name = f'paper-{SUPPORTED_VERSION}-{build}.jar'
        require(download.get('name') == name, f'Unexpected server filename for BETA build {build}.')
        url = f'https://fill-data.papermc.io/v1/objects/{checksum}/{name}'
        require(download.get('url') == url,
                f'BETA build {build} must use its checksum-addressed official HTTPS download URL.')
        published = record.get('time')
        require(isinstance(published, str) and published, f'Missing publication time for BETA build {build}.')
        reviewed[build] = {'version': SUPPORTED_VERSION, 'build': build, 'channel': 'BETA',
                         'api': api_version(build), 'sha256': checksum,
                         'download_name': name, 'download_url': url, 'published_at': published}
    require(reviewed, f'Official metadata contains no BETA Paper {SUPPORTED_VERSION} builds.')
    return reviewed


def read_targets():
    return json.loads((Path(__file__).resolve().parents[2] / 'gradle/paper-targets.json').read_text())


def compare(pinned, records):
    reviewed = reviewed_builds(records)
    latest = reviewed[max(reviewed)]
    require(latest['build'] >= pinned['build'],
            f'Latest official BETA build {latest["build"]} is older than pinned build '
            f'{pinned["build"]}; refusing a downgrade or stale metadata.')
    require(pinned['build'] in reviewed, 'Pinned build missing from the reviewed channel.')
    require(reviewed[pinned['build']]['sha256'] == pinned['sha256'],
            f'Pinned SHA-256 does not match official metadata for the same build {pinned["build"]}.')
    # BETA development follows the reviewed Library build. A newer release needs
    # a separate decision and is never substituted for either runtime.
    targets = read_targets()
    require((targets['version'], targets['channel']) == (SUPPORTED_VERSION, 'BETA'),
            'Unexpected version or channel in paper-targets.json.')
    require(targets['library'] == {key: pinned[key] for key in ('build', 'sha256')},
            'Pinned Paper build must match the reviewed Library build and SHA-256.')
    compatibility = targets['compatibility']
    require(compatibility['build'] in reviewed and compatibility['build'] != pinned['build']
            and reviewed[compatibility['build']]['sha256'] == compatibility['sha256'],
            'Compatibility build missing, duplicated or changed in official metadata.')
    status = 'current' if latest['build'] == pinned['build'] else 'update-needed'
    if targets.get('reviewedOnly') == {key: latest[key] for key in ('build', 'sha256')}:
        status = 'reviewed-pin'
    return {'status': status, 'pinned': pinned, 'compatibility': reviewed[compatibility['build']],
            'latest': latest}, 2 if status == 'update-needed' else 0


def main(argv=None):
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('--properties', type=Path,
                        default=Path(__file__).resolve().parents[2] / 'gradle.properties')
    try:
        args = parser.parse_args(argv)
        pinned = read_pinned(args.properties)
        result, status = compare(pinned, fetch_builds())
        result.update(source=BUILDS_URL, checked_at=datetime.now(timezone.utc).isoformat())
        print(json.dumps(result, indent=2))
        return status
    except (CheckError, OSError, ValueError, KeyError, TypeError) as error:
        print(f'Paper BETA check failed: {error}', file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
