#!/usr/bin/env python3
"""Run only newly created, loopback-only Paper fixtures. Never deploy to a source server."""
import argparse
from contextlib import closing
import csv
from datetime import datetime, timedelta, timezone
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import socket
import sqlite3
import subprocess
import sys
import tempfile
import threading
import time
import zipfile


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def runtime_target(properties, metadata, digest):
    family = properties['shopchestPaperVersion']
    build = metadata.get('paper-build', '')
    channel = metadata.get('paper-channel')
    require(family == metadata.get('paper-target') == '26.4.1'
            and re.fullmatch('[1-9][0-9]*', build)
            and channel in {'ALPHA', 'BETA', 'STABLE', 'RECOMMENDED'}
            and metadata.get('build') == properties['shopchestBuild']
            and metadata.get('version') == properties['shopchestVersion']
            and metadata.get('paper-api-version') == f'{family}.build.{build}-{channel.lower()}'
            and metadata.get('paper-sha256') == digest and re.fullmatch('[0-9a-f]{64}', digest),
            'Paper binary or release metadata does not match the frozen candidate')
    return {'build': int(build), 'sha256': digest, 'api': metadata['paper-api-version']}


def verify_boot(log, runtime):
    require(f"Loading Paper 26.4.1-{runtime['build']}-" in log, "Unexpected running Paper build")
    require(f"Implementing API version {runtime['api']}" in log, "Unexpected running Paper API")


def verify_config_edit(command, config):
    """Wait for each console result before checking the complete disposable file."""
    original = config.read_bytes()
    edited, count = re.subn(rb'(?m)^hologram-text-scale: 0\.5$', b'hologram-text-scale: 0.8', original)
    require(count == 1, 'Expected one default hologram text scale in the migrated fixture')
    prefix = 'shops config set hologram-text-scale '
    command(prefix + '2', 'No change saved. Use a value between 0.5 and 1.25.')
    require(config.read_bytes() == original, 'Rejected scale changed config.yml')
    for value, expected in (('0.8', edited), ('0.5', original)):
        # Paper can put terminal colors around the property name and the saved value.
        reply = re.sub(r'\x1b\[[0-9;]*m', '', command(prefix + value, 'Changed '))
        require(f'Changed hologram-text-scale to {value}.' in reply, 'Unexpected config save result')
        require(config.read_bytes() == expected, f'Scale {value} was not saved cleanly or changed other settings')


def review_log(text, local_only):
    """Report each sandbox-denied external check separately. Never waive plugin errors by substring."""
    text = re.sub(r'\x1b\[[0-9;]*m', '', text)
    header = r'^\[\d\d:\d\d:\d\d (?:INFO|WARN|ERROR)\]: '
    network = {
        '[PlaceholderAPI] Failed to download anti malware hash check list from https://check.placeholderapi.com':
            'placeholderapi-checklist',
        '[PlaceholderAPI] Failed to download expansion information': 'placeholderapi-expansions',
        '[PaperVersionFetcher] Error while parsing version list': 'paper-version',
        '[PaperVersionFetcher] Error while parsing version': 'paper-version',
    }
    blocked, errors = {}, []
    for record in re.split(f'(?={header})', text, flags=re.M):
        lines = record.strip().splitlines()
        if not lines:
            continue
        suspicious = [line for line in lines if 'ERROR' in line or 'Exception' in line or '_SMOKE_FAIL' in line]
        if not suspicious:
            continue
        message = re.sub(header, '', lines[0])
        problem = [line for line in lines[1:] if line in suspicious]
        category = None
        if local_only:
            if message in network and problem == ['java.net.SocketException: Operation not permitted']:
                category = network[message]
            elif (message == '[PlotSquared/UpdateUtility] Unable to check for updates. Error: Operation not permitted'
                  and not problem):
                category = 'plotsquared-update'
            elif message == 'Failed to connect' and problem in (
                    ['com.mojang.authlib.exceptions.MinecraftClientException: Services are unavailable'],
                    ['com.mojang.authlib.exceptions.MinecraftClientException: Failed to read from '
                     'https://discovery.minecraftservices.com/minecraft/client due to Operation not permitted',
                     'Caused by: java.net.SocketException: Operation not permitted']):
                category = 'mojang-services'
            elif (message == '*** Error obtaining version information! Cannot fetch version info ***'
                  and blocked.get('paper-version') and not problem):
                category = 'paper-version'
        if category:
            blocked[category] = blocked.get(category, 0) + 1
        else:
            errors.extend(suspicious)
    return errors, blocked


def verify_failure_log(label, errors):
    """The deliberate startup failure must be the only unexpected behavior."""
    expected = {
        'missing-economy': ['[ShopChest] Could not find any Vault economy dependency!'],
        'unavailable-database': [
            '[ShopChest] No database access. Disabling ShopChest',
            '[ShopChest] Failed to initialize pool: [SQLITE_CANTOPEN] '
            'Unable to open the database file (unable to open database file)',
        ],
    }
    messages = [re.sub(r'^\[\d\d:\d\d:\d\d ERROR\]: ', '', line) for line in errors]
    require(label in expected and sorted(messages) == sorted(expected[label]),
            f'{label}: unexpected failure log entries {messages[:8]}')


def seed_featured(db):
    """Add one legacy featured listing per owner, only inside the stopped synthetic baseline fixture."""
    rows = db.execute('SELECT vendor,id,world FROM shopchest_shops ORDER BY id').fetchall()
    require(len(rows) == 2 and len({row[0] for row in rows}) == 2
            and all(row[2] == 'stable-fixture' for row in rows), 'Expected two synthetic owners')
    require(not db.execute('SELECT 1 FROM shopchest_storefront_featured').fetchone(), 'Already seeded')
    db.executemany('INSERT INTO shopchest_storefront_featured(owner_uuid,position,shop_id) VALUES(?,0,?)',
                   [(owner, shop) for owner, shop, _ in rows])


def upgrade_snapshot(db):
    """Compare persisted business data. A retry may advance an account's internal lock counter."""
    snapshot = {}
    for suffix in ('storefront_displays', 'storefront_featured', 'advertising_accounts', 'advertising_passes',
                   'advertisement_requests', 'advertising_credit_settlements', 'advertising_credit_redemptions',
                   'advertising_dispatch_state', 'advertising_queue_state'):
        columns = 'owner_uuid,credits,allow_offline' if suffix == 'advertising_accounts' else '*'
        rows = db.execute(f'SELECT {columns} FROM shopchest_{suffix} ORDER BY 1,2').fetchall()
        require(rows, f'No baseline fixture rows for {suffix}')
        snapshot[suffix] = {'count': len(rows), 'sha256': hashlib.sha256(json.dumps(rows).encode()).hexdigest()}
    require(snapshot['storefront_displays']['count'] == 1 and snapshot['storefront_featured']['count'] == 2,
            'Missing display or featured listings')
    return snapshot


def resolve_runtime(explicit_home=None):
    """Select an installed Oracle JDK 27 without consulting PATH or downloading a JDK."""
    for name in ('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS'):
        if os.environ.get(name):
            raise RuntimeError('Unset JAVA_TOOL_OPTIONS, JDK_JAVA_OPTIONS and _JAVA_OPTIONS '
                               'before running Paper verification; they can override JVM identity properties.')
    home = explicit_home or os.environ.get('ONE_MB_TEST_JAVA_HOME')
    if not home:
        if sys.platform != 'darwin':
            raise RuntimeError('Set ONE_MB_TEST_JAVA_HOME to an installed Oracle JDK 27.')
        try:
            home = subprocess.run(['/usr/libexec/java_home', '-F', '-v', '27'],
                                  capture_output=True, text=True, check=True, timeout=30).stdout.strip()
        except (OSError, subprocess.SubprocessError) as error:
            raise RuntimeError('Oracle JDK 27 was not found. Install it or set '
                               'ONE_MB_TEST_JAVA_HOME to a valid installed Oracle JDK 27.') from error
    if not home:
        raise RuntimeError('Oracle JDK 27 discovery returned no installed home.')
    home = Path(home).expanduser().resolve()
    for executable in ('java', 'javac'):
        binary = home / 'bin' / executable
        if not binary.is_file() or not os.access(binary, os.X_OK):
            raise RuntimeError(f'Oracle JDK 27 requires an executable {binary}. '
                               'Set ONE_MB_TEST_JAVA_HOME to a valid installed Oracle JDK 27.')
    try:
        probe = subprocess.run([str(home / 'bin/java'), '-XshowSettings:properties', '-version'],
                               capture_output=True, text=True, check=True, timeout=30)
    except (OSError, subprocess.SubprocessError) as error:
        raise RuntimeError(f'Cannot run Oracle JDK 27 at {home}.') from error
    output = probe.stdout + probe.stderr
    properties = dict(re.findall(r'^\s*(java\.[\w.]+)\s*=\s*(.*?)\s*$', output, re.M))
    version = properties.get('java.specification.version')
    vendor = properties.get('java.vendor')
    actual_home = properties.get('java.home')
    if version != '27' or vendor != 'Oracle Corporation':
        raise RuntimeError(f'Expected Oracle JDK 27 at {home}; found Java {version}, vendor {vendor}. '
                           'Set ONE_MB_TEST_JAVA_HOME to a valid installed Oracle JDK 27.')
    if not actual_home or Path(actual_home).resolve() != home:
        raise RuntimeError(f'The selected JDK home {home} does not match the running JVM home {actual_home}.')
    return home, properties, output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--paper-jar', type=Path, help='Override the path to the exact Paper JAR selected at build time')
    parser.add_argument('--mojang-jar', type=Path,
                        help='Use this local vanilla JAR after verifying Paperclip’s SHA-256')
    parser.add_argument('--dependencies', type=Path, required=True,
                        help='Read-only source of Vault, CMI, CMILib, LuckPerms, WorldEdit, WorldGuard JARs')
    parser.add_argument('--placeholderapi', action='store_true',
                        help='Also require a PlaceholderAPI JAR in --dependencies and verify it is enabled')
    parser.add_argument('--protection-hooks', type=Path, metavar='PRIVATE_CACHE',
                        help='Check PlotSquared/BentoBox hooks enabled and disabled using a frozen local JAR cache')
    upgrades = parser.add_mutually_exclusive_group()
    # Build numbers cross release branches. Store the exact release label and schema per baseline.
    archives = {
        828: ('1.15.5-SNAPSHOT', 2, 'e7a0348f2ade1b2e666f6d3e8817d6a3d57d981b62c52c34cb2f87c62e75b607'),
        831: ('1.15.6-SNAPSHOT', 2, '74eed54ff91ef34609ff839e5f006942a7a982302fb0cf6af63f736b4ec1001a'),
        840: ('1.16.0-SNAPSHOT', 2, '13e30c0e281f7fcd6219d2271fd74c96d1504baf641a030994e77851eee29e55'),
        856: ('1.16.1-SNAPSHOT', 3, '0926072c77e0f7aea43881a17becfb950412ece22567b04c3c155172a8d450cd'),
        857: ('1.15.5-SNAPSHOT', 2, '2f00676e89eb645fa4ff91fb6c6740cd2a7c0d58ceaefc7603549d8dfa6cb470'),
        858: ('1.15.5-SNAPSHOT', 2, 'abd233e6b94dc3041e44bc62164988ac95863c4af24362bb998892769f85302a'),
        859: ('1.15.5-SNAPSHOT', 2, 'ae6c553c6d475c18f4eb5163edb2d69f6f7d68879e37d62ca144695a64fe267d'),
        861: ('1.16.1-SNAPSHOT', 3, '8f4a6d3e9dca23eeae9117241d7059e5ab793d8b762e732343bea775cb0451b2'),
        863: ('1.16.2', 3, '66c240a96452d478162e953f40a542dc5f9af5586f413316cf2f34921df02ba8'),
    }
    baselines = (820, *archives)
    for build in baselines:
        upgrades.add_argument(f'--upgrade-from-{build}', type=Path, metavar='PRIVATE_BUILD_DIRECTORY',
                              help=f'Seed with archived build {build}, upgrade, restart and restore the backup')
    parser.add_argument('--local-only', action='store_true',
                        help='On macOS restrict the disposable Paper process to local network connections')
    parser.add_argument('--luckperms-libs', type=Path, help='Local LuckPerms dependency JAR cache only')
    parser.add_argument('--java-home', type=Path,
                        help='Installed Oracle JDK 27 override; otherwise use ONE_MB_TEST_JAVA_HOME '
                             'or macOS java_home -F -v 27')
    parser.add_argument('--copper-lifecycle', action='store_true',
                        help='Also verify copper shop state changes, chunk/restart recovery and world unload/reload')
    parser.add_argument('--bolt', type=Path, help='Also exercise private shop trades with the reviewed Bolt 1.2.37 JAR')
    parser.add_argument('--autosell-dependencies', type=Path,
                        help='Read-only JAR source for 1MB Library Core and AutoSell; enables purchase safety checks')
    args = parser.parse_args()
    try:
        java_home, java_properties, java_output = resolve_runtime(args.java_home)
    except RuntimeError as error:
        parser.error(str(error))
    java = java_home / 'bin/java'
    runtime_command = [str(java), '-Xms512M', '-Xmx2G', '-jar', 'paper.jar', '--nogui']
    if args.local_only:
        require(sys.platform == 'darwin' and Path('/usr/bin/sandbox-exec').exists(),
                'The local network profile requires macOS sandbox-exec')
        require(args.mojang_jar and args.luckperms_libs, 'Supply local Mojang and LuckPerms JARs')
        profile = ('(version 1) (allow default) (deny network-outbound (remote ip "*:*")) '
                   '(allow network-outbound (remote ip "localhost:*"))')
        runtime_command = ['/usr/bin/sandbox-exec', '-p', profile, *runtime_command]
    print(f'Paper test JVM: {java} | {java_properties.get("java.runtime.version")} | '
          f'{java_properties["java.vendor"]}', flush=True)
    root = Path(__file__).resolve().parents[2]
    properties = dict(line.split('=', 1) for line in (root / 'gradle.properties').read_text().splitlines()
                      if line and not line.startswith('#') and '=' in line)
    artifact_name = (f"1MB-ShopChest-v{properties['shopchestVersion']}-"
                     f"{int(properties['shopchestBuild']):03}-j25-26.4.1.jar")
    artifact = root / 'plugin/build/libs' / artifact_name
    require(artifact.is_file(), 'Build the release JAR first')
    with zipfile.ZipFile(artifact) as candidate:
        metadata = dict(line.split('=', 1) for line in candidate.read('shopchest-build.properties').decode().splitlines()
                        if '=' in line)
    if not args.paper_jar:
        number = metadata.get('paper-build', '')
        require(re.fullmatch('[1-9][0-9]*', number), 'Missing Paper build in JAR')
        args.paper_jar = root / '.gradle/shopchest-paper' / f'paper-26.4.1-{number}.jar'
    runtime = runtime_target(properties, metadata, sha256(args.paper_jar))
    wanted = {'Vault', 'CMI', 'CMILib', 'LuckPerms', 'WorldEdit', 'WorldGuard'}
    if args.placeholderapi:
        wanted.add('PlaceholderAPI')
    dependencies = {}
    for source in args.dependencies.glob('*.jar'):
        with zipfile.ZipFile(source) as jar:
            if 'plugin.yml' not in jar.namelist():
                continue
            descriptor = jar.read('plugin.yml').decode()
            match = re.search(r'^name:\s*[\'"]?([\w-]+)', descriptor, re.M)
            if match and match[1] in wanted:
                require(match[1] not in dependencies, f'Duplicate {match[1]} JAR')
                dependencies[match[1]] = source
    require(dependencies.keys() == wanted, f'Missing dependency JARs: {wanted - dependencies.keys()}')
    if args.bolt:
        require(args.local_only and args.copper_lifecycle, 'Bolt requires the isolated copper trade fixture')
        require(sha256(args.bolt) == 'a290973a093935df31626aff1841507ee488e90be52a51990f1ff3645aa495a6',
                'Unexpected Bolt 1.2.37 digest')
        dependencies['Bolt'] = args.bolt
    if args.autosell_dependencies:
        optional = {'1MB-CMIAPI-Lib', '1MB-CMIAPI-AutoSell'}
        for source in args.autosell_dependencies.glob('*.jar'):
            with zipfile.ZipFile(source) as jar:
                if 'plugin.yml' not in jar.namelist():
                    continue
                match = re.search(r'^name:\s*[\'\"]?([\w-]+)', jar.read('plugin.yml').decode(), re.M)
                if match and match[1] in optional:
                    require(match[1] not in dependencies, f'Duplicate {match[1]} JAR')
                    dependencies[match[1]] = source
        require(optional <= dependencies.keys(), 'Missing actual 1MB Core/AutoSell dependency JARs')
    baseline, upgrade = next(((number, getattr(args, f'upgrade_from_{number}'))
                              for number in baselines if getattr(args, f'upgrade_from_{number}')),
                             (None, None))
    hooks = args.protection_hooks
    hook_libraries = {}
    if hooks:
        require(args.local_only and not upgrade and not args.copper_lifecycle, 'Use a separate local hook fixture')
        extras = {'PlotSquared', 'BentoBox', 'Multiverse-Core'}
        root_cache = hooks.resolve(strict=True)
        for key, digest in json.loads((root_cache / 'sha256.json').read_text()).items():
            relative = Path(key)
            require(not relative.is_absolute() and '..' not in relative.parts, 'Invalid library path')
            source = (root_cache / relative).resolve(strict=True)
            require(source.is_relative_to(root_cache) and source.is_file() and sha256(source) == digest,
                    f'Invalid or changed optional dependency: {key}')
            if relative.parts[0] == 'libraries':
                require(relative.suffix in {'.pom', '.jar'}, 'Only library JARs and POMs are permitted')
                hook_libraries[relative] = source
            elif relative.parent in (Path('plugins'), Path(str(runtime['build']))):
                with zipfile.ZipFile(source) as jar:
                    name = re.search(r'^name:\s*([\w-]+)', jar.read('plugin.yml').decode(), re.M)[1]
                    require(name in extras and name not in dependencies, 'Unexpected or duplicate optional plugin')
                    dependencies[name] = source
        require(extras <= dependencies.keys() and hook_libraries, 'Missing protection test dependencies')
    if upgrade:
        require(not args.copper_lifecycle, 'Use separate fresh worlds for copper and upgrade cases')
        if baseline in archives:
            version, baseline_schema, plugin_hash = archives[baseline]
            previous = upgrade / f'libs/1MB-ShopChest-v{version}-{baseline}-j25-26.4.1.jar'
            digests = (plugin_hash,
                       '04801f986cccf4f9548f16e23f11b901f5b759d8fa17fa8e39356a77d0e064f4',
                       '096f76629cb209371ee6dc70c06503584c6b9a55e6bccbd8d4a327f9029608b9')
        else:
            baseline_schema = 2
            previous = upgrade / 'libs/1MB-ShopChest-v1.15.4-SNAPSHOT-820-j25-26.4.jar'
            digests = ('6d5d99c59a5fd10092df27b4daf781703882aee64c75f71dc023e84bf70fe27f',
                       'edee26e6c2a0496afababd2dc5a909e5c001644148a44077869bc74866bf2462',
                       'e46700dc0f3c9d0a66b3927de6548ee99d8f12507cf051122afcf155ce94a5ed')
        seeder = upgrade / 'paper-smoke/PaperStableSmoke.jar'
        advertising = upgrade / 'paper-smoke/AdvertisingFairnessSmoke.jar'
        require((sha256(previous), sha256(seeder), sha256(advertising)) == digests,
                'Unrecognized baseline or fixture JAR')
        with zipfile.ZipFile(previous) as old_jar:
            legacy = dict(line.split('=', 1) for line in old_jar.read('shopchest-build.properties').decode().splitlines()
                          if '=' in line)
            require(legacy.get('build') == str(baseline), 'Wrong archived build metadata')
            legacy_api = legacy['paper-api-version']
    servers = root / 'servers'
    servers.mkdir(exist_ok=True)
    server = Path(tempfile.mkdtemp(prefix=f"paper-26.4.1-{runtime['build']}-", dir=servers))
    print(f'Isolated server and evidence: {server}', flush=True)
    plugins = server / 'plugins'
    plugins.mkdir()
    shutil.copy2(args.paper_jar, server / 'paper.jar')
    require(sha256(server / 'paper.jar') == runtime['sha256'], 'Paper copy changed')
    if args.mojang_jar:
        with zipfile.ZipFile(server / 'paper.jar') as jar:
            digest, _, name = jar.read('META-INF/download-context').decode().strip().split('\t')
        require(name == 'mojang_26.4.1.jar', 'Unexpected Paperclip filename')
        (server / 'cache').mkdir()
        shutil.copy2(args.mojang_jar, server / 'cache' / name)
        require(sha256(server / 'cache' / name) == digest, 'Vanilla SHA-256 mismatch')
    fixture_names = ['PaperStableSmoke', 'ShopTransferSmoke', 'CmiCompatibilitySmoke', 'ShopMenuSmoke', 'AdvertisingFairnessSmoke', 'ShopMenuChatPrivacySmoke']
    if args.copper_lifecycle:
        fixture_names.append('CopperLifecycleSmoke')
    if args.autosell_dependencies:
        fixture_names.append('AutoSellPurchaseSmoke')
    fixtures = [root / 'plugin/build/paper-smoke' / f'{name}.jar' for name in fixture_names]
    if upgrade or hooks:
        fixtures = [p for p in fixtures if p.name == 'PaperStableSmoke.jar'
                    or (upgrade and p.name == 'AdvertisingFairnessSmoke.jar')]
    for relative, source in hook_libraries.items():
        target = server / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
        require(sha256(target) == sha256(source), 'Local library changed')
    active = [previous, seeder, advertising] if upgrade else [artifact, *fixtures]
    for jar in [*active, *dependencies.values()]:
        shutil.copy2(jar, plugins / jar.name)
        require(sha256(jar) == sha256(plugins / jar.name), f'Copy mismatch for {jar.name}')
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', 0))
        port = probe.getsockname()[1]
    (server / 'server.properties').write_text(
        f'server-ip=127.0.0.1\nserver-port={port}\n'
        'online-mode=false\nwhite-list=true\nenforce-whitelist=true\n'
        'enable-query=false\nenable-rcon=false\nview-distance=2\nsimulation-distance=2\n'
        'level-name=stable-fixture\nlevel-type=minecraft:flat\ngenerate-structures=false\n'
        'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1}],"biome":"minecraft:plains"}\n'
        'max-players=1\npause-when-empty-seconds=-1\nspawn-protection=0\n')
    (server / 'eula.txt').write_text('eula=true\n')
    shop_config = 'enable-economy-log: true\nstorefront-discovery:\n  location-scope: GLOBAL\n'
    if upgrade:
        # A small hand-authored operator override set. Never copy a production configuration.
        shop_config = ('enable-economy-log: false\ncreative-select-item: false\ngui:\n  auto-wrap-tooltips: false\n'
                       'storefront-discovery:\n  location-scope: GLOBAL\nadvertising:\n  minimum-online-players: 6\n')
        for hook in ('worldguard', 'towny', 'authme', 'plotsquared', 'uskyblock', 'askyblock', 'bentobox',
                     'islandworld', 'griefprevention', 'areashop'):
            shop_config += f'enable-{hook}-integration: false\n'
    if hooks:
        # Seed Paper's local profile cache with synthetic fixture identities only.
        expires = (datetime.now(timezone.utc) + timedelta(days=7)).strftime('%Y-%m-%d %H:%M:%S %z')
        (server / 'usercache.json').write_text(json.dumps([
            {'uuid': '98e15927-4dd2-4b2b-91b8-928f402d9871', 'name': 'InsideFixture', 'expiresOn': expires},
            {'uuid': '00000000-0000-0000-0009-01faeaf01111', 'name': '.OutsideFixture', 'expiresOn': expires},
        ]))
        # Only the shop at x=4 is public. The second fixture shop at x=8 stays outside the region.
        shop_config = ('enable-economy-log: true\nstorefront-discovery:\n  location-scope: MARKETPLACE\n'
                       '  marketplace-world: stable-fixture\n  marketplace-region: shops\n')
        region_folder = plugins / 'WorldGuard/worlds/stable-fixture'
        region_folder.mkdir(parents=True)
        (region_folder / 'regions.yml').write_text(
            'regions:\n  shops:\n    type: cuboid\n    priority: 1\n    members: {}\n    owners: {}\n'
            '    flags: {}\n    min: {x: 2, y: 90, z: 2}\n    max: {x: 4, y: 100, z: 4}\n')
        region_fixture = (region_folder / 'regions.yml').read_text()
        shop_config += ''.join(f'enable-{hook}-integration: true\n' for hook in ('worldguard', 'plotsquared', 'bentobox'))
    for folder, config in {
        'CMI': 'LanguageDownload: false\nEconomy:\n  Enabled: true\n',
        'CMILib': 'LanguageDownload: false\nAutoUpdate: false\n',
        'bStats': 'enabled: false\n',
        'ShopChest': shop_config,
    }.items():
        (plugins / folder).mkdir()
        (plugins / folder / 'config.yml').write_text(config)
    if args.luckperms_libs:
        libs = plugins / 'LuckPerms/libs'
        libs.mkdir(parents=True)
        for jar in args.luckperms_libs.glob('*.jar'):
            require(jar.is_file() and not jar.is_symlink() and zipfile.is_zipfile(jar),
                    'Invalid LuckPerms dependency')
            shutil.copy2(jar, libs / jar.name)
    (server / 'config').mkdir()
    (server / 'config/paper-global.yml').write_text('spark:\n  enabled: false\n')
    receipt = {'paper_build': runtime['build'], 'compiled_api': runtime['api'],
               'paper_sha256': sha256(server / 'paper.jar'), 'artifact': artifact_name,
               'artifact_sha256': sha256(artifact), 'port': port,
               'upgrade_from': baseline if upgrade else None,
               'copper_lifecycle': args.copper_lifecycle,
               'bolt': bool(args.bolt),
               'autosell': bool(args.autosell_dependencies),
               'local_only': args.local_only,
               'protection_hooks': bool(hooks),
               'placeholderapi': args.placeholderapi,
               'fixtures': {p.name: sha256(p) for p in fixtures},
               'dependencies': {n: {'file': p.name, 'sha256': sha256(p)} for n, p in dependencies.items()},
               'java_home': str(java_home),
               'java_version': java_properties.get('java.runtime.version'),
               'java_vendor': java_properties['java.vendor'],
               'java': java_output,
               'runs': []}

    def run(label, action, failure=None, chat_mode='legacy'):
        healthy = failure is None
        if healthy:
            # CMI requires a full restart when changing its legacy/Paper chat implementation.
            # Only this fresh disposable server's settings are changed.
            chat = plugins / 'CMI/Settings/Chat.yml'
            chat.parent.mkdir(parents=True, exist_ok=True)
            enabled = 'true' if chat_mode == 'modern' else 'false'
            if chat.exists():
                updated, count = re.subn(r'(?m)^  UsePaperType: (?:true|false)[ \t]*$',
                                         f'  UsePaperType: {enabled}', chat.read_text())
                require(count == 1, 'Expected exactly one CMI Chat.UsePaperType setting')
                chat.write_text(updated)
            else:
                chat.write_text(f'Chat:\n  UsePaperType: {enabled}\n')
        if args.autosell_dependencies and healthy:
            # Fresh synthetic profile only. Never copy live settings or player data.
            auto = plugins / '1MB-CMIAPI/AutoSell'
            auto.mkdir(parents=True, exist_ok=True)
            (auto / 'data.yml').write_text('profiles:\n  00000000-0000-0000-0009-01faeaf05555:\n'
                                           '    name: AutoSellProbe\n    enabled: true\n')
            (auto / 'config.yml').write_text('selling:\n  require-inventory-not-open: false\n')
        with socket.socket() as probe:
            probe.bind(('127.0.0.1', port))
        log = server / f'verification-{label}.log'
        incoming = queue.Queue()
        with log.open('w') as output:
            process = subprocess.Popen(runtime_command,
                                       cwd=server, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                       stderr=subprocess.STDOUT, text=True, bufsize=1)
            def read():
                for line in process.stdout:
                    output.write(line)
                    output.flush()
                    incoming.put(line)
                incoming.put(None)
            reader = threading.Thread(target=read, daemon=True)
            reader.start()

            def wait(marker, timeout=120):
                end = time.monotonic() + timeout
                observed = []
                while time.monotonic() < end:
                    try:
                        line = incoming.get(timeout=1)
                    except queue.Empty:
                        continue
                    require(line is not None, f'{label}: exited before {marker}; see {log}')
                    observed.append(line)
                    require('_SMOKE_FAIL' not in line, f'{label}: fixture failed; see {log}')
                    if marker in line:
                        return ''.join(observed)
                raise AssertionError(f'{label}: timeout waiting for {marker}; see {log}')

            def command(value, marker, timeout=120):
                process.stdin.write(value + '\n')
                process.stdin.flush()
                return wait(marker, timeout=timeout)

            try:
                startup = wait('Done (', timeout=300)
                verify_boot(startup, runtime)
                if healthy and 'shops in already loaded chunks' not in startup:
                    wait('shops in already loaded chunks')
                if failure and failure not in startup:
                    wait(failure)
                print(f'{label}: server ready', flush=True)
                if upgrade or hooks:
                    old = label in (f'baseline-{baseline}', f'rollback-{baseline}')
                    if hooks:
                        for name in ('PlotSquared', 'BentoBox', 'Multiverse-Core'):
                            require(f'Enabling {name} v' in startup and f'Disabling {name} v' not in startup,
                                    f'{label}: {name} not enabled')
                    status = command('shops debug status', '=== End ShopChest support report ===')
                    hooks_line = next((line for line in status.splitlines() if 'Active hooks:' in line), '')
                    if label == 'hooks-on':
                        for name in ('PlotSquared', 'WorldGuard', 'BentoBox'):
                            require(re.search(rf'\b{name} \S+ enabled\b', hooks_line),
                                    f'{label}: {name} inactive in ShopChest diagnostics')
                    else:
                        require('Active hooks: none' in hooks_line, f'{label}: hook unexpectedly active')
                    expected_build = str(baseline) if old else properties['shopchestBuild']
                    expected_api = legacy_api if old else runtime['api']
                    for value in (f"build {expected_build} | target Java 25", expected_api, "Economy: CMIEconomy",
                                  f"initialized yes | connection valid | schema {baseline_schema if old else 3}"):
                        require(value in status, f'{label}: missing {value}')
                    if not old:
                        require('Public catalogue:' in status and 'last refresh' in status and 'Discovery scope:' in status,
                                f'{label}: catalogue diagnostics missing')
                        if label == 'hooks-off':
                            require('WorldGuard region missing' in status, 'Missing region warning with hooks off')
                    command(f'stablesmoke {action}', 'STABLE_SMOKE_PASS')
                    if hooks:
                        scope = 'GLOBAL' if label == 'global' else 'MARKETPLACE'
                        require(f'Discovery scope: {scope}' in status, 'Wrong discovery scope')
                        exports = plugins / 'ShopChest/exports/marketplace'
                        pair = [exports / f'marketplace-snapshot.{ext}' for ext in ('json', 'csv')]
                        if label != 'hooks-off':
                            require('WorldGuard region available' in status, 'Fixture region is missing')
                            marker = f'with {2 if scope == "GLOBAL" else 1} eligible scoped listings'
                            if marker not in log.read_text():
                                wait(marker, timeout=30)
                            result = command('shops admin export marketplace', 'private review artifacts', timeout=20)
                            require('Reviewed 1 eligible /warp shops rows' in result, 'Wrong export candidates')
                            snapshot = json.loads(pair[0].read_text())
                            with pair[1].open(newline='') as source:
                                rows = list(csv.DictReader(source))
                            require(snapshot['counts']['published'] == 1
                                    and [row['ownerName'] for row in snapshot['listings']] == ['InsideFixture']
                                    and [row['owner_name'] for row in rows] == ['InsideFixture']
                                    and rows[0]['captured_at'] == snapshot['metadata']['capturedAt'],
                                    f'{label}: incorrect marketplace export')
                            receipt.setdefault('marketplace_exports', []).append(label)
                        else:
                            before = [sha256(path) for path in pair]
                            command('shops admin export marketplace', 'Existing exports were kept.', timeout=15)
                            require(before == [sha256(path) for path in pair], 'Failed capture replaced prior files')
                            receipt['unavailable_export_preserved'] = True
                        target = 'shops profile shopowner 98e15927-4dd2-4b2b-91b8-928f402d9871'
                        query = 'shops search sell category:all'
                        if label == 'hooks-on':
                            page = command(query, 'Location: stable-fixture 4, 100, 4', timeout=30)
                            page += command(target, 'Stable compatibility', timeout=30)
                            require('1 with room across 1 storefront' in page and 'BedrockFixture' not in page
                                    and 'Location: stable-fixture 8,' not in page, 'Out-of-scope listing leaked')
                            # This process runs only in the newly created loopback fixture.
                            command('rg remove -w stable-fixture shops', 'removed', timeout=20)
                            missing = command('shops debug status', '=== End ShopChest support report ===')
                            require('WorldGuard region missing' in missing, 'Removed region still active')
                            hidden = command(query + ' 1', '1 result changed', timeout=20)
                            for suffix in ('', ' shops'):
                                hidden += command(target + suffix, 'This storefront is not currently public.', timeout=20)
                            require('Location:' not in hidden and 'Java Fixture' not in hidden
                                    and 'Stable compatibility' not in hidden, 'Stale region exposed public details')
                            receipt['revoked_marketplace'] = True
                        elif label == 'hooks-off':
                            if 'Public shop catalogue is ready' not in log.read_text():
                                wait('Public shop catalogue is ready', timeout=30)
                            blocked = command(query, 'Funds are checked when you trade.', timeout=20)
                            require('0 with room across 0 storefronts' in blocked, 'Missing region exposed listings')
                            receipt['missing_marketplace'] = True
                    if upgrade:
                        if action == 'verify':
                            require('[ShopChest] Loaded 1 Storefront Display' in log.read_text(),
                                    f'{label}: persisted display not loaded before showcase')
                        command('stablesmoke showcase', 'SHOWCASE_READY')
                        command(f'adfairnesssmoke {action}', 'AD_FAIRNESS_SMOKE_PASS')
                    audit = command('shops admin audit all', 'Dry run only:')
                    require('Ready: 2' in audit and 'Known issues: 0' in audit, f'{label}: audit failed')
                    if upgrade and not old:
                        age_filter, expected_age = ('unknown', 'age unknown') if baseline_schema == 2 else ('newer-7d', 'age 0d')
                        age = command(f'shops admin audit age:{age_filter} state:ready', 'Dry run only:')
                        require('Ready: 2' in age and expected_age in age, 'Original creation dates changed')
                        history = command('shops admin recent 00000000-0000-0000-0009-01faeaf01111', 'No recorded trades')
                        require('logging is disabled' in history and 'Private history for' in history,
                                'Missing disabled logging notice or staff target')
                    print(f'{label}: UUIDs, items, terms, profiles, displays and audit passed', flush=True)
                elif healthy:
                    status = command('shops debug status', '=== End ShopChest support report ===')
                    for value in [f"build {properties['shopchestBuild']} | target Java 25 / Paper 26.4.1",
                                  runtime['api'], 'Economy: CMIEconomy',
                                  'initialized yes | connection valid | schema 3',
                                  'Public catalogue:', 'last refresh', 'Discovery scope: GLOBAL',
                                  'Active hooks: WorldGuard ']:
                        require(value in status, f'{label}: missing {value}; see {log}')
                    expected = {'LuckPerms': 'enabled',
                                'PlaceholderAPI': 'enabled' if args.placeholderapi else 'missing'}
                    for name, state in expected.items():
                        require(re.search(rf'\b{name} (?:[^,\r\n]+ )?{state}(?=,|$)', status, re.M),
                                f'{label}: expected {name} {state} in ShopChest diagnostics; see {log}')
                    command('shops info', 'Open the ShopChest player guide:')
                    verify_config_edit(command, plugins / 'ShopChest/config.yml')
                    print(f'{label}: rejected invalid scale, saved 0.8 and restored config.yml exactly', flush=True)
                    if label == 'restart':
                        require('Unresolved trades requiring manual review: 1' in log.read_text(),
                                'Restart did not report the outstanding synthetic hold')
                        command('shops removeall 98e15927-4dd2-4b2b-91b8-928f402d9871', '0 shops removed, 1 held or failed')
                        command('stablesmoke recover', 'TRADE_RECOVERY_PASS')
                    basic = command(f'stablesmoke {action}', 'STABLE_SMOKE_PASS')
                    require('MATERIALS_PASS count=28' in basic, 'New material suite did not run')
                    menu = command('shopmenusmoke', 'SHOP_MENU_SMOKE_PASS')
                    require('guided=private,fees,permissions,variant,repeat,back' in menu, 'Missing guided creation checks')
                    require('stockAccess=open,revocation,clicks,drag' in menu and 'reset-veto,rejoin' in menu,
                            'Missing stock access or interrupted selector checks')
                    require('discovery=directions,categories,permission,held,variants' in menu,
                            'Missing discover menu or real product variant checks')
                    require('owner=dashboard,periods,history,permissions' in menu, 'Owner dashboard checks missing')
                    require('stockConflict=label,inert,unchanged' in menu, 'Conflicting owner record checks missing')
                    require('featured=variants,primary,order,stale' in menu, 'Featured menu checks missing')
                    command(f'chatprivacysmoke {chat_mode}', 'CHAT_PRIVACY_SMOKE_PASS')
                    command(f'adfairnesssmoke {action}', 'AD_FAIRNESS_SMOKE_PASS')
                    if args.copper_lifecycle:
                        copper = command(f'coppersmoke {action}', 'COPPER_SMOKE_PASS', timeout=300)
                        if args.bolt:
                            require('BOLT_CONTAINER_PASS' in copper, 'Single, barrel or paired stock quotes missing')
                            require('BOLT_TRADE_PASS' in copper, 'Private shop trade and changed-lock checks missing')
                        require('TRADE_PROTECTION_PASS' in copper and 'PARTIAL_TRADE_PASS' in copper
                                and 'RESTOCK_DISPLAY_PASS' in copper, 'Trade safety, partial-stack or restock checks missing')
                        require('COPPER_WORLD_RELOAD_PASS' in copper,
                                f'{label}: world unload/reload verification did not complete')
                    command('cmicompat smoke', 'CMI_COMPAT_SMOKE_PASS')
                    command('transfersmoke', 'TRANSFER_SMOKE_PASS')
                    buyers = command('shops search sell category:all', 'Funds are checked when you trade.')
                    require('At search time' in buyers and
                            ('2 with room across 2 storefronts' in buyers or '3 with room across' in buyers),
                            'Expected both seeded shops to accept full bundles')
                    if args.copper_lifecycle:
                        owner_id = '00000000-0000-0000-0009-01faeaf02222'
                        recent = command(f'shops admin recent {owner_id} 2', 'This page:')
                        require(owner_id in recent and 'Private history for' in recent and 'Recent trades' in recent,
                                'Missing customer or owner transaction activity')
                    if args.autosell_dependencies:
                        purchases = command('autosellpurchasesmoke', 'AUTOSELL_PURCHASE_SMOKE_PASS')
                        require('SHOP_SITE_PASS' in purchases, 'Missing persisted shop creation checks')
                        require('SHOP_FEES_PASS' in purchases and 'CONTAINER_SAFETY_PASS' in purchases,
                                'Missing container safeguards, paid creation or refund checks')
                    if label == 'first-start':
                        command('stablesmoke bulk', 'BULK_FIXTURE_READY')
                        command('shops removeall 00000000-0000-0061-0000-000000000007', 'Removed all (')
                    shop_count = 3 if args.copper_lifecycle else 2
                    command('shops reload', f'Successfully reloaded {shop_count} shop/s.')
                    command('stablesmoke verify', 'STABLE_SMOKE_PASS')
                    command('cmicompat smoke', 'CMI_COMPAT_SMOKE_PASS')
                    if action == 'verify':
                        command('cmicompat verifyvisual', 'CMI_COMPAT_VISUAL_VERIFY_PASS')
                    command('cmicompat preparevisual', 'CMI_COMPAT_VISUAL_SAVED')
                    command('cmi reload', 'CMI Configs and locale files reloaded!')
                    command('cmil reload', 'CMIL Configs and locale files reloaded!')
                    command('cmicompat verifyvisual', 'CMI_COMPAT_VISUAL_VERIFY_PASS')
                    command('cmicompat smoke', 'CMI_COMPAT_SMOKE_PASS')
                    command('stablesmoke verify', 'STABLE_SMOKE_PASS')
                    audit = command('shops admin audit all', 'Dry run only:')
                    require(f'Ready: {shop_count}' in audit and 'Known issues: 0' in audit, f'{label}: audit failed')
                    selected = command('shops admin audit owner:00000000-0000-0000-0009-01faeaf01111 '
                                       'world:stable-fixture product:shulker_box state:ready age:newer-7d', 'Dry run only:')
                    require('Ready: 1' in selected and 'age 0d' in selected, f'{label}: five-filter audit failed')
                    command('shops admin advertise currency status', 'No AFK Shrine Token')
                    if label == 'first-start':
                        profile = 'shops profile shopowner 98e15927-4dd2-4b2b-91b8-928f402d9871'
                        command(profile, 'Stable compatibility')
                        command(profile + ' shops', 'Java Fixture')
                        command('stablesmoke hold', 'TRADE_HOLD_PASS')
                        for suffix in ('', ' shops'):
                            dormant = command(profile + suffix, 'This storefront is not currently public.')
                            require('Java Fixture' not in dormant and 'Stable compatibility' not in dormant,
                                    'A review hold exposed the dormant storefront')
                    inspection = command('shops admin trade 00000000-0000-0061-0000-000000000001', 'Read-only receipt.')
                    expected_state = 'PENDING' if label == 'first-start' else 'FAILED'
                    expected_holds = 3 if label == 'first-start' else 0
                    require(f'State: {expected_state}' in inspection and f'Holds: {expected_holds}' in inspection
                            and 'stage:' in inspection and 'Created:' in inspection and 'updated:' in inspection,
                            'Read-only receipt is missing state, holds or timestamps')
                    print(f'{label}: metadata, persistence, displays, transfers and audit passed', flush=True)
            finally:
                if process.poll() is None:
                    process.stdin.write('stop\n')
                    process.stdin.flush()
                    try:
                        process.wait(timeout=60)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        process.wait(timeout=10)
                        raise AssertionError(f'{label}: clean shutdown timed out')
                reader.join(timeout=5)
        require(process.returncode == 0, f'{label}: process exit {process.returncode}')
        text = log.read_text()
        require('All RegionFile I/O tasks to complete' in text, f'{label}: missing completed world shutdown')
        errors, blocked = review_log(text, args.local_only)
        if blocked:
            print(f'{label}: network checks blocked by local profile {blocked}', flush=True)
        if healthy:
            require('[ShopChest] Disabling ShopChest' in text and 'Shutdown completed.' in text,
                    f'{label}: missing plugin/database shutdown')
            require(not errors, f'{label}: unexpected errors: {errors[:8]}; see {log}')
            dbpath = plugins / 'ShopChest/shops.db'
            if upgrade and label == f'baseline-{baseline}':
                require(dbpath.is_file() and dbpath.resolve() == server / 'plugins/ShopChest/shops.db',
                        'Refusing to seed outside the new disposable fixture')
                with closing(sqlite3.connect(dbpath.as_uri() + '?mode=rw', uri=True)) as fixture, fixture:
                    seed_featured(fixture)
            with closing(sqlite3.connect(dbpath.as_uri() + '?mode=ro', uri=True)) as db:
                require(db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', 'SQLite integrity failed')
                columns = [row[1] for row in db.execute('PRAGMA table_info(shopchest_shops)')]
                rows = db.execute('SELECT * FROM shopchest_shops ORDER BY id').fetchall()
                migrating = bool(upgrade) and baseline_schema == 2
                old_schema = migrating and label in (f'baseline-{baseline}', f'rollback-{baseline}')
                require(('created_ms' in columns) != bool(old_schema), f'{label}: unexpected shop schema')
                if not old_schema:
                    require(columns[-1] == 'created_ms', 'Unexpected creation column order')
                    require(all(row[-1] is None if migrating else isinstance(row[-1], int) and row[-1] > 0
                                for row in rows), 'Invalid shop creation timestamp')
                    if migrating:
                        # Compare every original field after separately asserting the new column remains null.
                        rows = [row[:-1] for row in rows]
                    indexes = {r[1] for r in db.execute('PRAGMA index_list(shopchest_economy_logs)')}
                    require(all(f'shopchest_economy_logs_{name}_idx' in indexes
                                for name in ('vendor_uuid', 'player_uuid', 'shop_id')), 'History indexes missing')
                require(len(rows) == (3 if args.copper_lifecycle else 2),
                        'Unexpected persisted shop count')
                if 'shops' in receipt:
                    require(rows == receipt['shops'], 'Persisted shop rows changed across restart')
                receipt['shops'] = rows
                if upgrade or hooks:
                    profiles = db.execute('SELECT * FROM shopchest_storefront_profiles ORDER BY owner_uuid').fetchall()
                    require(len(profiles) == 2, 'Expected exactly two synthetic profiles')
                    digest = hashlib.sha256(json.dumps(profiles).encode()).hexdigest()
                    require(receipt.setdefault('profiles_sha256', digest) == digest, 'Profile rows changed')
                    tables = {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
                    journal = {'shopchest_trade_receipts', 'shopchest_trade_holds'}
                    expected_journal = set() if old and baseline == 820 else journal
                    require((journal & tables) == expected_journal, 'Unexpected journal schema')
                    config = (plugins / 'ShopChest/config.yml').read_text()
                    for value in (line.strip() for line in shop_config.splitlines() if not line.endswith(':')):
                        require(value in config, f'Lost operator override {value}')
                    digest = sha256(plugins / 'ShopChest/config.yml')
                    if hooks:
                        receipt.setdefault('hook_configs', {})[label] = digest
                    else:
                        require(receipt.setdefault('configuration_sha256', digest) == digest, 'Configuration changed')
                        snapshot = upgrade_snapshot(db)
                        for name, result in snapshot.items():
                            require(receipt.setdefault('legacy_rows', {}).setdefault(name, result) == result,
                                    f'{label}: {name} rows changed across upgrade or rollback')
                    current = previous if old else artifact
                    require(sha256(plugins / current.name) == sha256(current), 'Plugin bytes changed')
                    receipt['runs'].append({'label': label, 'log': str(log), 'exit': process.returncode,
                                            'artifact': current.name, 'sha256': sha256(current),
                                            'blocked_network_checks': blocked})
                    (server / 'verification.json').write_text(json.dumps(receipt, indent=2) + '\n')
                    print(f'{label}: clean shutdown and exact stored rows passed', flush=True)
                    return
                outcomes = dict(db.execute('SELECT status,COUNT(*) FROM shopchest_trade_receipts GROUP BY status'))
                locks = db.execute('SELECT COUNT(*) FROM shopchest_trade_holds').fetchone()[0]
                held = 1 if label == 'first-start' else 0
                require(outcomes.get('PENDING', 0) == held and locks == held * 3 and not outcomes.get('REVIEW'),
                        f'{label}: unexpected open trades {outcomes} / {locks}')
                counts = receipt.setdefault('transactions', [])
                prior_states = counts[-1]['states'] if counts else {}
                completed = (50 if action == 'seed' else 52) if args.copper_lifecycle else 0
                fees = int(bool(args.autosell_dependencies))
                completed += 7 * fees  # Four AutoSell trades, two nested-item trades and a paid creation.
                require(outcomes.get('FINALIZED', 0) == completed + prior_states.get('FINALIZED', 0),
                        f'{label}: wrong number of completed trades {outcomes}')
                require(outcomes.get('REFUNDED', 0) == int(args.copper_lifecycle) + fees + prior_states.get('REFUNDED', 0),
                        f'{label}: refund check failed {outcomes}')
                cancelled = 8 * int(args.copper_lifecycle) + 2 * fees + int(label == 'restart') + int(bool(args.bolt))
                require(outcomes.get('FAILED', 0) == cancelled + prior_states.get('FAILED', 0),
                        f'{label}: unexpected denial or recovery count {outcomes}')
                history = db.execute('SELECT COUNT(*) FROM shopchest_economy_logs').fetchone()[0]
                paid_shops = (len(counts) + 1) * fees
                require(history == outcomes.get('FINALIZED', 0) - paid_shops,
                        f'{label}: duplicate or missing history rows')
                if fees:
                    for stage in ('created', 'creation-veto', 'removal-paid'):
                        total = db.execute('SELECT COUNT(*) FROM shopchest_trade_receipts WHERE stage=?', (stage,)).fetchone()[0]
                        require(total == paid_shops, f'{label}: unexpected fee stage count {stage}={total}')
                counts.append({'label': label, 'states': outcomes, 'holds': locks, 'history': history})
                queued = db.execute("SELECT COUNT(*) FROM shopchest_advertisement_requests WHERE status='QUEUED'").fetchone()[0]
                capacity = db.execute('SELECT open_count FROM shopchest_advertising_queue_state WHERE singleton_id=1').fetchone()[0]
                require(queued == 0 and capacity == queued, 'Advertising expiry leaked queue capacity')
                receipt['advertising_queue'] = {'queued': queued, 'reserved_capacity': capacity}
        else:
            verify_failure_log(label, errors)
            require(failure in text, 'Expected dependency failure was not detected')
            require('[ShopChest] Disabling ShopChest' in text, 'Dependency failure did not disable ShopChest')
            require('Asynchronous' not in text and 'Could not pass event' not in text,
                    'Dependency failure violated the scheduler contract')
        receipt['runs'].append({'label': label, 'exit': process.returncode, 'log': str(log),
                                'blocked_network_checks': blocked,
                                'cmi_chat_mode': chat_mode if healthy else None})
        (server / 'verification.json').write_text(json.dumps(receipt, indent=2) + '\n')
        print(f'{label}: clean shutdown passed', flush=True)

    if hooks:
        run('hooks-on', 'seed', chat_mode='modern')
        config_path = plugins / 'ShopChest/config.yml'
        config = config_path.read_text()
        for hook in ('worldguard', 'plotsquared', 'bentobox'):
            key = f'enable-{hook}-integration: '
            require(config.count(key + 'true') == 1, 'Expected one active hook')
            shop_config = shop_config.replace(key + 'true', key + 'false')
            config = config.replace(key + 'true', key + 'false')
        config_path.write_text(config)
        run('hooks-off', 'verify', chat_mode='modern')
        # Restore just the synthetic geometry after shutdown. Leave all protection hooks off.
        (region_folder / 'regions.yml').write_text(region_fixture)
        run('marketplace-only', 'verify', chat_mode='modern')
        config = config_path.read_text()
        setting = 'location-scope: MARKETPLACE'
        require(config.count(setting) == 1, 'Unexpected discovery scope')
        config_path.write_text(config.replace(setting, 'location-scope: GLOBAL'))
        shop_config = shop_config.replace(setting, 'location-scope: GLOBAL')
        run('global', 'verify', chat_mode='modern')
        print(f'PASS: {server / "verification.json"}', flush=True)
        return
    if upgrade:
        # Only the disposable folder is touched. Each transition occurs after a verified clean stop.
        run(f'baseline-{baseline}', 'seed', chat_mode='modern')
        backup = server / 'before-upgrade'
        backup.mkdir()
        shutil.copytree(plugins / 'ShopChest', backup / 'ShopChest')
        for jar in (previous, seeder, advertising):
            (plugins / jar.name).rename(backup / jar.name)
        for jar in (artifact, *fixtures):
            shutil.copy2(jar, plugins / jar.name)
        run('upgraded', 'verify', chat_mode='modern')
        run('upgraded-restart', 'verify', chat_mode='modern')
        after = server / 'after-upgrade'
        after.mkdir()
        for name in (artifact.name, *(fixture.name for fixture in fixtures), 'ShopChest'):
            (plugins / name).rename(after / name)
        shutil.copytree(backup / 'ShopChest', plugins / 'ShopChest')
        for jar in (previous, seeder, advertising):
            shutil.copy2(backup / jar.name, plugins / jar.name)
        run(f'rollback-{baseline}', 'verify', chat_mode='modern')
        print(f'PASS: {server / "verification.json"}', flush=True)
        return

    run('first-start', 'seed', chat_mode='legacy')
    run('restart', 'verify', chat_mode='modern')
    run('legacy-chat-restart', 'verify', chat_mode='legacy')
    # A directory in place of the fixture DB makes SQLite connection fail deterministically.
    dbpath = plugins / 'ShopChest/shops.db'
    saved_db = plugins / 'ShopChest/shops.db.successful-fixture'
    dbpath.rename(saved_db)
    dbpath.mkdir()
    try:
        run('unavailable-database', None, failure='No database access. Disabling ShopChest')
    finally:
        dbpath.rmdir()
        saved_db.rename(dbpath)
    # Dependency failure uses only the disposable fixture, never source plugin directories.
    disabled = server / 'plugins-disabled'
    disabled.mkdir()
    moved = []
    for source in list(plugins.glob('*.jar')):
        if source.name not in {artifact.name, dependencies['Vault'].name}:
            source.rename(disabled / source.name)
            moved.append(source.name)
    try:
        run('missing-economy', None, failure='Could not find any Vault economy dependency!')
    finally:
        for name in moved:
            (disabled / name).rename(plugins / name)
    print(f'PASS: {server / "verification.json"}', flush=True)


if __name__ == '__main__':
    main()
