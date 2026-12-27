# Paper 253 and local dependency preparation

Date: 2026-11-16. This record covers target review and staging, before the new
menu candidate's build and runtime verification. The maintained project server
stayed stopped. No live server was accessed.

## Paper target

The fresh [official 26.3 build index](https://fill.papermc.io/v3/projects/paper/versions/26.3/builds)
identified [build 253](https://fill.papermc.io/v3/projects/paper/versions/26.3/builds/253)
as the latest STABLE build, published 2026-11-15T17:14:05Z. The updated pin passed
`python3 scripts/verification/check-paper-stable.py` with exit 0.

- API: `26.3.build.253-stable`.
- Server SHA-256: `f9df8e19f4bdee97dbded48095391ea69c64342a4e19624db4f5e0d0136dfe0b`.
- API SHA-256: `7b901c675be32f7e2e9d6a790968af1916dd13864b32cdce58e6a77e4c2a1bb3`.
- Javadoc SHA-256: `f45e7d552957e18dbbb1ea5602dea05bc8e9404f31ebdf04cd246ddadac2e25e`.

The exact API and Javadoc JARs matched the checksums in their
[published module metadata](https://repo.papermc.io/repository/maven-public/io/papermc/paper/paper-api/26.3.build.253-stable/paper-api-26.3.build.253-stable.module).
The live [documentation index](https://docs.papermc.io/llms.txt),
[roadmap](https://docs.papermc.io/paper/dev/roadmap/),
[global configuration](https://docs.papermc.io/paper/reference/global-configuration/),
and [world configuration](https://docs.papermc.io/paper/reference/world-configuration/)
were reviewed. Safe exploit-protection defaults remain unchanged.

The sole [252-to-253 upstream change](https://github.com/PaperMC/Paper/commit/63e41db999978b24fefa4c48a286748c99ffbc95)
adds the World Clock and Timeline APIs. API comparison found 13 added classes,
nine changed classes, and no removed classes. Inventory APIs are unchanged;
the normalized deprecation list is identical. ShopChest does not use the affected
world-time or time-skip APIs. The exact inventory event Javadocs require view
changes to run on the next tick; cancelling drag events prevents their item
distribution. The menu implementation must follow these contracts.

PaperScript staged `servers/Paper-26.3/Paper-26.3-253.jar` and independently
verified its SHA-256 against fresh official metadata. Its deployment lock,
process, world-lock and port checks passed before and after staging. The previous
252 JAR remains in PaperScript's backup archive; last-launched metadata was preserved.

## Local dependencies

Official version sources were checked: the
[CMI update endpoint](https://api.spigotmc.org/legacy/update.php?resource=3742),
[CMILib downloads](https://www.zrips.net/cmilib/),
[LuckPerms metadata](https://metadata.luckperms.net/data/all), and
[PlaceholderAPI releases](https://github.com/PlaceholderAPI/PlaceholderAPI/releases).

| Plugin | Previous | Prepared version | Source |
| --- | --- | --- | --- |
| CMI | 9.8.11.0 | 9.8.11.3 | CMIBot local JAR |
| CMILib | 1.6.1.0 | 1.6.1.4 | Official Zrips download |
| LuckPerms | 5.5.85 | 5.5.91 | CMIBot local JAR |
| PlaceholderAPI | 2.12.3 | 2.12.3, unchanged | Already current; identical to CMIBot JAR |

The [public CMI API](https://github.com/Zrips/CMI-API/blob/master/pom.xml) remains
9.8.6.4, matching the existing compile dependency. No new GUI dependency is needed.

Prepared JAR SHA-256 values:

- CMI: `59d9633a41b79b29433c67fdcecda1a871b08a52cea675da24f165f44a0ff06f`.
- CMILib: `70dd77411430e3e62b84ea5bff715127d5c4343f35ec7d68c04d2f305a74de8c`.
- LuckPerms: `2a6834c51830b133ec8763703391b20240f7a3b4748746503251a45d70cf1b39`.
- PlaceholderAPI: `fde03259f5af6938f3c33eeb4d814000a1adabf1d2304ce14970be81f609a437`.

Replacement used manifest identity, ZIP integrity checks, a deployment lock,
recoverable backups, staging files and atomic installation. No duplicate active
manifests remain, including in the update directory. Six unrelated plugin JARs
were preserved. Backups are in
`servers/Paper-26.3/plugins-disabled/dependency-backups/gui-2026-11-16/`.
Detailed metadata, comparisons and installation evidence are retained in the
ignored `.scratch/paper-253-2026-11-16/` directory. Runtime compatibility must be
verified with the new candidate's disposable suite before release.
