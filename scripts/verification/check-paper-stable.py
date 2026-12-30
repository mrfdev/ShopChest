#!/usr/bin/env python3
"""Resolve the newest official build of exactly the configured Paper family."""
import argparse
from datetime import datetime, timezone
import hashlib
from http.client import HTTPException
import json
import os
from pathlib import Path
import re
import sys
import tempfile
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET
import zipfile


SUPPORTED_VERSION = '26.4.1'
BUILDS_URL = f'https://fill.papermc.io/v3/projects/paper/versions/{SUPPORTED_VERSION}/builds'
USER_AGENT = 'ShopChest-Local-Build/2.0 (https://github.com/mrfdev/ShopChest)'
KNOWN_CHANNELS = {'ALPHA', 'BETA', 'STABLE', 'RECOMMENDED'}
ROOT = Path(__file__).resolve().parents[2]


class CheckError(Exception):
    pass


class ArgumentParser(argparse.ArgumentParser):
    def error(self, message):
        raise CheckError(message)


def require(condition, message):
    if not condition:
        raise CheckError(message)


def valid_sha(value):
    return isinstance(value, str) and re.fullmatch(r'[0-9a-f]{64}', value)


def read_family(path):
    keys = [line.strip() for line in path.read_text().splitlines() if line.strip().startswith('shopchestPaper')]
    require(keys == [f'shopchestPaperVersion={SUPPORTED_VERSION}'],
            f'Expected only shopchestPaperVersion={SUPPORTED_VERSION}. Do not pin a build or change families.')
    return SUPPORTED_VERSION


def request(url):
    return Request(url, headers={'User-Agent': USER_AGENT, 'Cache-Control': 'no-cache, no-store, max-age=0',
                                 'Pragma': 'no-cache'})


def fetch_json(url):
    try:
        with urlopen(request(url), timeout=30) as response:
            payload = response.read(4 * 1024 * 1024 + 1)
        require(len(payload) <= 4 * 1024 * 1024, 'Official metadata exceeds the 4 MiB limit.')
        return json.loads(payload)
    except (OSError, HTTPException, ValueError) as error:
        raise CheckError(f'Cannot freshly check official Paper metadata at {url}: {error}') from error


def fetch_builds():
    return fetch_json(BUILDS_URL)


def select_latest(records):
    require(isinstance(records, list) and records, 'Expected a non-empty list of Paper builds.')
    by_build = {}
    for record in records:
        require(isinstance(record, dict), 'Malformed Paper build record.')
        version = record.get('version', SUPPORTED_VERSION)
        if isinstance(version, dict):
            version = version.get('id')
        require(version == SUPPORTED_VERSION, 'Wrong Paper family in official metadata.')
        build = record.get('id')
        require(type(build) is int and build > 0 and build not in by_build, 'Invalid or duplicate Paper build.')
        require(record.get('channel') in KNOWN_CHANNELS, f'Unknown Paper channel for build {build}.')
        by_build[build] = record

    build = max(by_build)
    record = by_build[build]
    channel = record['channel']
    download = record['downloads']['server:default']
    sha = download['checksums']['sha256']
    require(valid_sha(sha), 'Invalid Paper server SHA-256.')
    name = f'paper-{SUPPORTED_VERSION}-{build}.jar'
    url = f'https://fill-data.papermc.io/v1/objects/{sha}/{name}'
    require(download.get('name') == name and download.get('url') == url,
            'Invalid checksum-addressed official server download.')
    require(isinstance(record.get('time'), str) and record['time'], 'Missing publication date.')
    return {'version': SUPPORTED_VERSION, 'build': build, 'channel': channel,
            'api': f'{SUPPORTED_VERSION}.build.{build}-{channel.lower()}', 'sha256': sha,
            'download_name': name, 'download_url': url, 'published_at': record['time']}


def guard_update(previous, latest):
    if not previous:
        return
    number = int(previous['build'])
    require(latest['build'] >= number, 'Received older metadata, refusing an automatic downgrade.')
    if number == latest['build']:
        require(all(previous[key] == latest[key] for key in ('sha256', 'api')),
                'Published build changed in place. Review the official files before continuing.')


def server_api_digest(jar, api):
    path = f'io/papermc/paper/paper-api/{api}/paper-api-{api}.jar'
    with zipfile.ZipFile(jar) as bundle:
        rows = [line.split('\t') for line in bundle.read('META-INF/libraries.list').decode().splitlines()]
        matches = [r for r in rows if len(r) == 3 and r[1].startswith('io.papermc.paper:paper-api:')]
        require(len(matches) == 1 and matches[0][1:] == [f'io.papermc.paper:paper-api:{api}', path],
                'Paper server and API coordinates disagree.')
        with bundle.open('META-INF/libraries/' + path) as embedded:
            digest = hashlib.file_digest(embedded, 'sha256').hexdigest()
        require(matches[0][0] == digest, 'Embedded Paper API digest mismatch.')
        return digest


def published_digest(api, suffix):
    path = f'io/papermc/paper/paper-api/{api}/paper-api-{api}.{suffix}'
    data = fetch_json('https://artifactory.papermc.io/artifactory/api/storage/universe/' + path)
    digest = data['checksums']['sha256']
    require(data['path'] == '/' + path and valid_sha(digest), f'Invalid Maven metadata for {path}.')
    return digest


def replace_text(path, text):
    with tempfile.NamedTemporaryFile(mode='w', dir=path.parent, delete=False) as output:
        output.write(text)
    os.replace(output.name, path)


def record_api(metadata, api, hashes):
    # Add only this Paper API coordinate. Never accept a replacement hash for
    # a known artifact or regenerate verification for any transitive dependency.
    require(re.fullmatch(re.escape(SUPPORTED_VERSION) + r'\.build\.[1-9][0-9]*-[a-z]+', api)
            and set(hashes) == {'jar', 'module', 'pom'} and all(valid_sha(v) for v in hashes.values()),
            'Malformed Paper API identity.')
    text = metadata.read_text()
    components = ET.fromstring(text).findall('.//{*}component')
    match = [c for c in components if c.get('group') == 'io.papermc.paper'
             and c.get('name') == 'paper-api' and c.get('version') == api]
    expected = {f'paper-api-{api}.{ext}': digest for ext, digest in hashes.items()}
    if match:
        actual = [(a.get('name'), digest.get('value')) for a in match[0].findall('{*}artifact')
                  for digest in a.findall('{*}sha256')]
        require(len(match) == 1 and sorted(actual) == sorted(expected.items()),
                f'Paper API {api} verification metadata differs from the published digests.')
        return
    lines = [f'      <component group="io.papermc.paper" name="paper-api" version="{api}">']
    for name, digest in sorted(expected.items()):
        lines += [f'         <artifact name="{name}">',
                  f'            <sha256 value="{digest}" origin="PaperMC Maven and verified Paperclip API"/>',
                  '         </artifact>']
    lines.append('      </component>')
    require(text.count('</components>') == 1, 'Invalid Gradle verification file.')
    index = text.rfind('\n', 0, text.index('</components>')) + 1
    updated = text[:index] + '\n'.join(lines) + '\n' + text[index:]
    ET.fromstring(updated)
    replace_text(metadata, updated)


def verify_api(jar, api, metadata):
    embedded = server_api_digest(jar, api)
    hashes = {ext: published_digest(api, ext) for ext in ('jar', 'module', 'pom')}
    require(hashes['jar'] == embedded, 'Published Maven API differs from the Paper server.')
    record_api(metadata, api, hashes)


def cache_server(latest, path):
    if path.exists():
        with path.open('rb') as current:
            require(hashlib.file_digest(current, 'sha256').hexdigest() == latest['sha256'],
                    f'Cached Paper file changed. Inspect {path}.')
        return
    with tempfile.TemporaryDirectory(dir=path.parent) as tmp:
        staged = Path(tmp) / 'server.jar'
        with urlopen(request(latest['download_url']), timeout=90) as stream, staged.open('wb') as output:
            while chunk := stream.read(1024 * 1024):
                require(output.tell() + len(chunk) <= 256 * 1024 * 1024, 'Oversized Paper server download.')
                output.write(chunk)
        with staged.open('rb') as downloaded:
            require(hashlib.file_digest(downloaded, 'sha256').hexdigest() == latest['sha256'],
                    'Paper server does not match official SHA-256.')
        staged.replace(path)


def resolve(root, latest):
    cache = root / '.gradle/shopchest-paper'
    cache.mkdir(parents=True, exist_ok=True)
    receipt = cache / 'selected.properties'
    previous = dict(line.split('=', 1) for line in receipt.read_text().splitlines()) if receipt.exists() else {}
    guard_update(previous, latest)
    server = cache / latest['download_name']
    cache_server(latest, server)
    verify_api(server, latest['api'], root / 'gradle/verification-metadata.xml')
    selection = ''.join(f'{key}={latest[key]}\n' for key in ('version', 'build', 'channel', 'api', 'sha256'))
    if not receipt.exists() or receipt.read_text() != selection:
        replace_text(receipt, selection)
    return selection


def main(argv=None):
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('--properties', type=Path, default=ROOT / 'gradle.properties')
    parser.add_argument('--resolve', action='store_true', help='Verify Paperclip and prepare exact local build inputs.')
    try:
        require(sys.version_info >= (3, 11), "Paper verification requires Python 3.11 or newer.")
        args = parser.parse_args(argv)
        read_family(args.properties)
        latest = select_latest(fetch_builds())
        if args.resolve:
            print(resolve(args.properties.resolve().parent, latest), end='')
        else:
            print(json.dumps(dict(latest=latest, source=BUILDS_URL, checked_at=datetime.now(timezone.utc).isoformat()),
                             indent=2))
        return 0
    except (CheckError, OSError, HTTPException, ValueError, KeyError, TypeError,
            zipfile.BadZipFile, ET.ParseError) as error:
        print(f'Paper check failed: {error}', file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
