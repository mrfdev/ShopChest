#!/usr/bin/env python3
"""Run only newly created, loopback-only Paper fixtures. Never deploy to a source server."""
import argparse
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
    parser.add_argument('--paper-jar', type=Path, required=True)
    parser.add_argument('--dependencies', type=Path, required=True,
                        help='Read-only source of Vault, CMI, CMILib, LuckPerms, WorldEdit, WorldGuard JARs')
    parser.add_argument('--placeholderapi', action='store_true',
                        help='Also require a PlaceholderAPI JAR in --dependencies and verify it is enabled')
    parser.add_argument('--java-home', type=Path,
                        help='Installed Oracle JDK 27 override; otherwise use ONE_MB_TEST_JAVA_HOME '
                             'or macOS java_home -F -v 27')
    parser.add_argument('--copper-lifecycle', action='store_true',
                        help='Also verify copper shop state changes, chunk/restart recovery and world unload/reload')
    parser.add_argument('--autosell-dependencies', type=Path,
                        help='Read-only JAR source for 1MB Library Core and AutoSell; enables purchase safety checks')
    args = parser.parse_args()
    try:
        java_home, java_properties, java_output = resolve_runtime(args.java_home)
    except RuntimeError as error:
        parser.error(str(error))
    java = java_home / 'bin/java'
    print(f'Paper test JVM: {java} | {java_properties.get("java.runtime.version")} | '
          f'{java_properties["java.vendor"]}', flush=True)
    root = Path(__file__).resolve().parents[2]
    properties = dict(line.split('=', 1) for line in (root / 'gradle.properties').read_text().splitlines()
                      if line and not line.startswith('#') and '=' in line)
    require(properties['shopchestPaperChannel'] == 'STABLE', 'Only STABLE is allowed')
    require(properties['shopchestPaperVersion'] == '26.3', 'Only Minecraft 26.3 is allowed')
    require(sha256(args.paper_jar) == properties['shopchestPaperSha256'], 'Paper SHA-256 mismatch')
    artifact_name = (f"1MB-ShopChest-v{properties['shopchestVersion']}-"
                     f"{int(properties['shopchestBuild']):03}-j25-26.3.jar")
    artifact = root / 'plugin/build/libs' / artifact_name
    require(artifact.is_file(), 'Build the release JAR first')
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
    servers = root / 'servers'
    servers.mkdir(exist_ok=True)
    server = Path(tempfile.mkdtemp(prefix='paper-26.3-stable-', dir=servers))
    print(f'Isolated server and evidence: {server}', flush=True)
    plugins = server / 'plugins'
    plugins.mkdir()
    shutil.copy2(args.paper_jar, server / 'paper.jar')
    fixture_names = ['PaperStableSmoke', 'ShopTransferSmoke', 'CmiCompatibilitySmoke']
    if args.copper_lifecycle:
        fixture_names.append('CopperLifecycleSmoke')
    if args.autosell_dependencies:
        fixture_names.append('AutoSellPurchaseSmoke')
    fixtures = [root / 'plugin/build/paper-smoke' / f'{name}.jar' for name in fixture_names]
    for jar in [artifact, *dependencies.values(), *fixtures]:
        shutil.copy2(jar, plugins / jar.name)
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
    for folder, config in {
        'CMI': 'Economy:\n  Enabled: true\n',
        'bStats': 'enabled: false\n',
        'ShopChest': 'storefront-discovery:\n  location-scope: GLOBAL\n',
    }.items():
        (plugins / folder).mkdir()
        (plugins / folder / 'config.yml').write_text(config)
    (server / 'config').mkdir()
    (server / 'config/paper-global.yml').write_text('spark:\n  enabled: false\n')
    receipt = {'paper_sha256': sha256(server / 'paper.jar'), 'artifact': artifact_name,
               'artifact_sha256': sha256(artifact), 'port': port,
               'copper_lifecycle': args.copper_lifecycle,
               'autosell': bool(args.autosell_dependencies),
               'placeholderapi': args.placeholderapi,
               'fixtures': {p.name: sha256(p) for p in fixtures},
               'dependencies': {n: {'file': p.name, 'sha256': sha256(p)} for n, p in dependencies.items()},
               'java_home': str(java_home),
               'java_version': java_properties.get('java.runtime.version'),
               'java_vendor': java_properties['java.vendor'],
               'java': java_output,
               'runs': []}

    def run(label, action, failure=None):
        healthy = failure is None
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
            process = subprocess.Popen([str(java), '-Xms512M', '-Xmx2G', '-jar', 'paper.jar', '--nogui'],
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
                if healthy and 'shops in already loaded chunks' not in startup:
                    wait('shops in already loaded chunks')
                if failure and failure not in startup:
                    wait(failure)
                print(f'{label}: server ready', flush=True)
                if healthy:
                    status = command('shops debug status', '=== End ShopChest support report ===')
                    for value in [f"build {properties['shopchestBuild']} | target Java 25 / Paper 26.3",
                                  properties['shopchestPaperApiVersion'], 'Economy: CMIEconomy',
                                  'initialized yes | connection valid | schema 2',
                                  'Active hooks: WorldGuard ']:
                        require(value in status, f'{label}: missing {value}; see {log}')
                    expected = {'LuckPerms': 'enabled',
                                'PlaceholderAPI': 'enabled' if args.placeholderapi else 'missing'}
                    for name, state in expected.items():
                        require(re.search(rf'\b{name} (?:[^,\r\n]+ )?{state}(?=,|$)', status, re.M),
                                f'{label}: expected {name} {state} in ShopChest diagnostics; see {log}')
                    command('shops info', 'Open the ShopChest player guide:')
                    command(f'stablesmoke {action}', 'STABLE_SMOKE_PASS')
                    if args.copper_lifecycle:
                        copper = command(f'coppersmoke {action}', 'COPPER_SMOKE_PASS', timeout=300)
                        require('COPPER_WORLD_RELOAD_PASS' in copper,
                                f'{label}: world unload/reload verification did not complete')
                    command('cmicompat smoke', 'CMI_COMPAT_SMOKE_PASS')
                    command('transfersmoke', 'TRANSFER_SMOKE_PASS')
                    if args.autosell_dependencies:
                        command('autosellpurchasesmoke', 'AUTOSELL_PURCHASE_SMOKE_PASS')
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
                    command('shops admin advertise currency status', 'No AFK Shrine Token')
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
        if healthy:
            require('[ShopChest] Disabling ShopChest' in text and 'Shutdown completed.' in text,
                    f'{label}: missing plugin/database shutdown')
            errors = [line for line in text.splitlines() if 'ERROR' in line or 'Exception' in line]
            require(not errors, f'{label}: unexpected errors: {errors[:8]}; see {log}')
            dbpath = plugins / 'ShopChest/shops.db'
            with sqlite3.connect(dbpath.as_uri() + '?mode=ro', uri=True) as db:
                require(db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', 'SQLite integrity failed')
                rows = db.execute('SELECT * FROM shopchest_shops ORDER BY id').fetchall()
                require(len(rows) == (3 if args.copper_lifecycle else 2),
                        'Unexpected persisted shop count')
                if 'shops' in receipt:
                    require(rows == receipt['shops'], 'Persisted shop rows changed across restart')
                receipt['shops'] = rows
        else:
            require(failure in text, 'Expected dependency failure was not detected')
            require('[ShopChest] Disabling ShopChest' in text, 'Dependency failure did not disable ShopChest')
            require('Asynchronous' not in text and 'Could not pass event' not in text,
                    'Dependency failure violated the scheduler contract')
        receipt['runs'].append({'label': label, 'exit': process.returncode, 'log': str(log)})
        (server / 'verification.json').write_text(json.dumps(receipt, indent=2) + '\n')
        print(f'{label}: clean shutdown passed', flush=True)

    run('first-start', 'seed')
    run('restart', 'verify')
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
