"""A disposable server must match the candidate artifact exactly."""
from contextlib import closing
import importlib.util
import json
import sqlite3
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location(
    'smoke', Path(__file__).with_name('run-paper-stable-smoke.py'))
smoke = importlib.util.module_from_spec(spec)
spec.loader.exec_module(smoke)
root = Path(__file__).resolve().parents[2]


class RuntimeMatrixTest(unittest.TestCase):
    def setUp(self):
        self.props = dict(line.split("=", 1) for line in (root / "gradle.properties").read_text().splitlines()
                          if "=" in line and not line.startswith("#"))

    def test_offline_classification_requires_the_exact_external_source_and_denial(self):
        messages = ("[00:00:00 ERROR]: [PaperVersionFetcher] Error while parsing version list\n"
                    "java.net.SocketException: Operation not permitted\n"
                    "[00:00:01 WARN]: Failed to connect\n"
                    "com.mojang.authlib.exceptions.MinecraftClientException: Services are unavailable\n"
                    "[00:00:02 ERROR]: [ShopChest] Error while parsing version list\n"
                    "java.net.SocketException: Operation not permitted\n"
                    "[00:00:03 ERROR]: [PaperVersionFetcher] Error while parsing version list\n"
                    "java.lang.IllegalArgumentException: bad version\n")
        errors, blocked = smoke.review_log(messages, True)
        self.assertEqual(4, len(errors))
        self.assertEqual({"paper-version": 1, "mojang-services": 1}, blocked)
        self.assertIn("[ShopChest]", errors[0])
        self.assertEqual(7, len(smoke.review_log(messages, False)[0]))

    def test_plot_update_block_is_specific_to_the_offline_check(self):
        message = "[14:00:00 ERROR]: [PlotSquared/UpdateUtility] Unable to check for updates. Error: Operation not permitted"
        self.assertEqual(([], {"plotsquared-update": 1}), smoke.review_log(message, True))
        self.assertTrue(smoke.review_log(message.replace("UpdateUtility", "Plot"), True)[0])
        self.assertTrue(smoke.review_log(message, False)[0])

    def test_expected_startup_failures_do_not_hide_another_error(self):
        economy = '[00:01:02 ERROR]: [ShopChest] Could not find any Vault economy dependency!'
        database = ['[00:02:03 ERROR]: [ShopChest] No database access. Disabling ShopChest',
                    '[00:02:03 ERROR]: [ShopChest] Failed to initialize pool: [SQLITE_CANTOPEN] '
                    'Unable to open the database file (unable to open database file)']
        smoke.verify_failure_log('missing-economy', [economy])
        smoke.verify_failure_log('unavailable-database', database)
        for errors in (database[:1], database + ['java.lang.IllegalStateException: unrelated'],
                       database + [economy], [economy], [], database * 2):
            with self.assertRaises(AssertionError):
                smoke.verify_failure_log('unavailable-database', errors)
        with self.assertRaises(AssertionError):
            smoke.verify_failure_log('missing-economy', [economy.replace('ShopChest', 'OtherPlugin')])

    def test_featured_rows_can_only_be_seeded_once_for_synthetic_shops(self):
        with closing(sqlite3.connect(':memory:')) as db:
            db.executescript('CREATE TABLE shopchest_shops(id,vendor,world);'
                             'CREATE TABLE shopchest_storefront_featured(owner_uuid,position,shop_id);'
                             'INSERT INTO shopchest_shops VALUES(1,"a","other"),(2,"b","stable-fixture");')
            with self.assertRaises(AssertionError):
                smoke.seed_featured(db)
            db.execute("UPDATE shopchest_shops SET world='stable-fixture'")
            smoke.seed_featured(db)
            with self.assertRaises(AssertionError):
                smoke.seed_featured(db)
            self.assertEqual([("a", 0, 1), ("b", 0, 2)],
                             db.execute('SELECT * FROM shopchest_storefront_featured ORDER BY shop_id').fetchall())

    def metadata(self, build):
        return {"paper-target": "26.4.1", "paper-build": str(build), "paper-channel": "BETA",
                "paper-api-version": f"26.4.1.build.{build}-beta", "paper-sha256": "a" * 64,
                "build": self.props["shopchestBuild"], "version": self.props["shopchestVersion"]}

    def test_exact_runtime_hash_and_build(self):
        for build, channel in ((94, "BETA"), (95, "BETA"), (120, "STABLE")):
            metadata = self.metadata(build)
            api = f"26.4.1.build.{build}-{channel.lower()}"
            metadata.update({"paper-channel": channel, "paper-api-version": api})
            row = smoke.runtime_target(self.props, metadata, "a" * 64)
            self.assertEqual(build, row["build"])
            boot = f"Loading Paper 26.4.1-{build}-main@abcdef0 (Implementing API version {api})"
            smoke.verify_boot(boot, row)
            with self.assertRaises(AssertionError):
                smoke.verify_boot(boot.replace(f"-{build}-", "-9-"), row)
            with self.assertRaises(AssertionError):
                smoke.verify_boot(boot.replace(api, "26.4.1.build.1-alpha"), row)

    def test_rejects_mismatched_runtime_and_release_metadata(self):
        for key in self.metadata(95):
            with self.subTest(key=key), self.assertRaises(AssertionError):
                smoke.runtime_target(self.props, self.metadata(95) | {key: "stale"}, "a" * 64)
        with self.assertRaises(AssertionError):
            smoke.runtime_target(self.props, self.metadata(95), "b" * 64)
        with self.assertRaises(AssertionError):
            smoke.runtime_target(self.props | {"shopchestPaperVersion": "26.3"}, self.metadata(95), "a" * 64)
