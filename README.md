# Dota2Helper

Dota2Helper is a Windows desktop application that recommends Dota 2 heroes against a visible enemy draft. It is built with Kotlin and Compose Desktop and can score matchups using bundled Dotabuff and OpenDota datasets.

## Download

Download the current version from the [latest GitHub release](https://github.com/IvanChugreev/Dota2Helper/releases/latest).

Release assets for Windows x64:

- `Dota2Helper-0.1.0-windows-x64.msi` — standard Windows installer.
- `Dota2Helper-0.1.0-windows-x64-portable.zip` — portable application with its own Java runtime.
- `SHA256SUMS.txt` — SHA-256 checksums for both packages.

The packages are currently unsigned. Windows SmartScreen may display an unknown-publisher warning. Verify that the file came from this repository and compare its checksum with `SHA256SUMS.txt` before running it.

### MSI installation

Download the MSI file and open it to install Dota2Helper. A separate Java installation is not required.

### Portable installation

Download the portable ZIP and extract the entire archive to a folder. Run `Dota2Helper.exe` from the extracted folder. Do not copy or run the EXE by itself: the adjacent `app` and `runtime` directories are required.

## Features

- Select the visible enemy heroes and their draft roles.
- Filter recommendations by your role or by a custom hero pool.
- Compare matchup advantage, sample size, and per-enemy results.
- Switch between bundled Dotabuff and OpenDota matchup snapshots.
- Save custom hero lists locally.

Hero images are loaded from the Steam CDN, so an internet connection is needed to display them. Matchup calculations use bundled JSON data and do not require Java or Python to be installed separately.

## Requirements for development

- Windows 10 or 11, x64.
- JDK 17.
- Python 3.10 or newer only when running the optional data export tools.

The Gradle wrapper downloads the remaining build dependencies.

## Run from source

```powershell
.\gradlew.bat run
```

## Tests and packaging

```powershell
.\gradlew.bat check
python -m unittest discover -s tools -p "test_*.py" -v
.\gradlew.bat createDistributable packageMsi
```

Native packages are written below `build\compose\binaries\main`. Compose/jpackage may fail when the project is stored in a path containing non-ASCII characters; use an ASCII-only checkout path or the GitHub Actions release workflow in that case.

## Matchup data

Bundled snapshots:

- `data/import_matchups.json` — Dotabuff matchup data.
- `data/opendota_matchups.json` — OpenDota matchup and hero-meta data.

At runtime, the app also checks for matching JSON files beside the application or in a `data` directory, allowing a bundled snapshot to be replaced without rebuilding the program.

### Dotabuff export

```powershell
python tools\dotabuff_export.py anti-mage axe --out data\import_matchups.json
python tools\dotabuff_export.py --all --resume --out data\import_matchups.json
```

Dotabuff may temporarily return `403 Forbidden` during a full export. The exporter applies a conservative request delay and retry backoff. It can also parse counter pages saved through a browser:

```powershell
python tools\dotabuff_export.py anti-mage --html-dir .\dotabuff_pages --out data\import_matchups.json
```

### OpenDota export

```powershell
python tools\opendota_export.py anti-mage axe --out data\opendota_matchups.json
python tools\opendota_export.py --all --resume --out data\opendota_matchups.json
```

Set `OPENDOTA_API_KEY` or pass `--api-key` if your OpenDota usage requires a key. Never commit API keys.

## Data sources and trademarks

The MIT License in this repository applies to the original source code, not to third-party data, names, logos, images, or trademarks. The bundled statistics are derived from [Dotabuff](https://www.dotabuff.com/pages/about) and the [OpenDota API](https://docs.opendota.com/). Their respective terms and rights continue to apply.

Dota 2 is a trademark of Valve Corporation. Dota2Helper is an independent community project and is not affiliated with or endorsed by Valve, Dotabuff, Elo Entertainment, or OpenDota.

## License

Original source code is available under the [MIT License](LICENSE).
