# SystemSellAddon

Category-based selling for [Paper](https://papermc.io/) with multiplier progression, enchantment worth, a searchable worth & enchantment ledger, and optional SQLite/MySQL sell history.

![SystemSellAddon Banner](docs/images/banner.png)

![Status](https://img.shields.io/badge/status-active-brightgreen)
![Paper](https://img.shields.io/badge/paper-1.21.x-blue)
![Java](https://img.shields.io/badge/java-21-orange)
![Version](https://img.shields.io/badge/version-1.1.0-black)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

---

## Highlights

- **Category Selling & Multiplier Progression** — Sell items through a 45-slot GUI with per-category progress, configurable multiplier caps, and multi-page progress paths when `max-multiplier` exceeds 20 tiers.
- **Tier-Up Celebrations** — Reaching a new multiplier tier triggers a title, subtitle, sound, and personal particles, with a distinct Max Tier announcement when you hit the cap.
- **Enchantment Worth & Level Multipliers** — Enchanted gear and enchanted books add configurable enchantment value with `exponential`, `linear`, or `flat` level scaling and per-enchantment overrides.
- **Market & Enchantment Ledgers (`/worth`)** — Browse item prices and open the **Enchantment Ledger** with themed icons per enchantment, per-level worth breakdowns, filtering, and conventional sorting (`Price: High -> Low`, `Price: Low -> High`, `Name: A -> Z`, `Name: Z -> A`, and `Max Level: High -> Low`).
- **Shulker Box Support** — Pays out priced contents plus box value, safely returns unpriced items and nested filled boxes after payment succeeds, and drops returned items if a player dies with the menu open.
- **Live Worth-Lore Overlay** — Displays live multiplied stack worth in inventories when [ProtocolLib](https://github.com/dmulloy2/ProtocolLib) is installed.
- **Optional Sell History** — Per-sale itemized logs backed by SQLite or MySQL with configurable retention.
- **MayorSystem Integration** — Automatically syncs `mayor-perks` and registers the perk source bridge when [MayorSystem](https://github.com/Louguerrier22/MayorSystem) is installed.

---

## Screenshots

![Tier-Up Celebration](docs/images/tier-up.gif)

![Sell GUI](docs/images/sell-gui.png)

![Progress GUI](docs/images/progress-gui.png)

![Worth GUI](docs/images/worth-gui.png)

![Enchantment Ledger](docs/images/enchant-worth-gui.png)

![Settings GUI](docs/images/settings-gui.png)

![History GUI](docs/images/history-gui.png)

---

## Requirements & Integrations

| Component | Status | Notes |
|---|---|---|
| [Paper](https://papermc.io/) `1.21.x` | Required | `api-version: 1.21` (tested on `1.21.8` – `1.21.11`) |
| [Java 21](https://adoptium.net/temurin/releases/?version=21) | Required | Runtime and build toolchain |
| [Vault](https://github.com/MilkBowl/Vault) + Economy Provider | Required | e.g. [EssentialsX Economy](https://github.com/EssentialsX/Essentials) or EzEconomy |
| [ProtocolLib](https://github.com/dmulloy2/ProtocolLib) | Optional | Enables live worth-lore overlay in inventories |
| [MayorSystem](https://github.com/Louguerrier22/MayorSystem) | Optional | Registers sell perks and applies active mayor bonuses |

---

## Quick Start

1. Drop `SystemSellAddon-1.1.0.jar` into `plugins/`.
2. Ensure **Vault** and an economy provider are installed.
3. Start the server once to generate `config.yml` and `prices.yml`.
4. Adjust multipliers, enchantment worth, or prices in `plugins/SystemSellAddon/`.
5. Apply changes with `/systemselladdon reload` or the Settings GUI.

---

## Commands & Permissions

### Player Commands

| Command | Description |
|---|---|
| `/sell` | Open the Sell GUI |
| `/sell history` | Open your sell history (requires `history.enabled`) |
| `/worth` | Open the Market Ledger (and Enchantment Ledger) |
| `/worth <item>` | Check the base price for a material |

### Admin Commands

| Command | Permission | Default | Description |
|---|---|---|---|
| `/sell history <player>` | `systemselladdon.history.other` | `op` | View another player's sell history |
| `/setworth <item> <price>` | `systemselladdon.setworth` | `op` | Update the price of a material in `prices.yml` |
| `/systemselladdon` | — | — | Show plugin information |
| `/systemselladdon settings` | `systemselladdon.settings` | `op` | Open the Settings GUI |
| `/systemselladdon reload` | `systemselladdon.reload` | `op` | Reload `config.yml` and `prices.yml` |
| `/systemselladdon resetworth [player\|all]` | `systemselladdon.resetworth` | `op` | Clear worth lore for a player or all online players |

*Note: History GUIs are player-only and cannot be opened from console.*

---

## Menus

| Menu | Description |
|---|---|
| **Sell GUI** | Place items in slots `0–35` and close to sell; click category icons (`36–44`) to inspect progression. Open menus return items on shutdown or disable. |
| **Progress GUI** | Per-category progress track showing completed, active, and locked tiers; paginates automatically when the cap spans more than 20 tiers. |
| **Market Ledger (`/worth`)** | Paginated item price browser with category filter, Left/Right-Click sort cycling, and a button to open the Enchantment Ledger. |
| **Enchantment Ledger** | Opened from `/worth`; displays every enchantment with a themed item icon, per-level worth breakdown, Books category multiplier, and sorting. |
| **Settings GUI** | Admin controls to toggle the plugin, toggle history logging, reload config, inspect ProtocolLib status, and open the Worth Reset menu. |
| **History GUI** | Paginated list of sold items with timestamps and worth (when `history.enabled` is true). |

---

## Configuration

All files live in `plugins/SystemSellAddon/`. See [docs/examples/config.yml](docs/examples/config.yml) and [docs/examples/prices.yml](docs/examples/prices.yml) for full examples.

### `config.yml`

| Section | Key Settings |
|---|---|
| `settings` | `enabled`, `base-multiplier`, `multiplier-increment`, `max-multiplier`, `worth-lore.enabled`, `worth-lore.format` |
| `level-prices` | `mode` (`formula` or `list`), `formula.*` (`base * growth^(level*exponent) + add-per-level*level`, clamped by `min`/`max`), `list`. Effective tier count follows `settings.max-multiplier` and `multiplier-increment` (bounded by `list.size` in list mode). |
| `enchantment-worth` | `enabled`, `default-base-worth`, `level-scaling` (`exponential`, `linear`, or `flat`), `level-multiplier`, `book-multiplier`, and per-enchant overrides under `enchants.<key>` (number or `{ base, level-multiplier }`). |
| `tier-up` | `enabled`, `particles`, `sound`, `max-sound` (dotted Minecraft sound keys; `""` for silence), plus `messages.tier-up-*`. |
| `database` | `type` (`sqlite` or `mysql`), `sqlite.file` (default `data.db`), and `mysql.*` (requires restart to switch backends). |
| `history` | `enabled`, `page_size`, `breakdown_max`, `retention_days`. |
| `mayor-perks` | Perk definitions synced into [MayorSystem](https://github.com/Louguerrier22/MayorSystem) on startup. |
| `messages` | Customizable player messages supporting `{prefix}` and `message-settings.show-item-breakdown`. |

### `prices.yml`

Prices are grouped under `TYPE` by category key:
`CROPS`, `ORES`, `MOBS`, `NATURAL`, `ARMOR_AND_TOOLS`, `FISH`, `BOOK`, `POTIONS`, `BLOCKS`.

---

## Data Storage & Developer API

- **SQLite:** Player data in `plugins/SystemSellAddon/data.db`; sell history in `plugins/SystemSellAddon/systemselladdon.db`.
- **MySQL:** Player data and sell history in the configured database.
- **Events:** `SystemSellAddonPayoutSummaryEvent` (totals only) and `SystemSellAddonPayoutEvent` (totals + per-category breakdown). Payouts already include internal multipliers.
- **Service API:** `SystemSellAddonApi` is registered with Bukkit's `ServicesManager`.

---

## Building from Source

```bash
./gradlew clean jar
```

Produces the thin upload jar in `build/libs/` — Paper downloads runtime dependencies declared in `plugin.yml -> libraries` automatically on startup.

```bash
./gradlew shadowJar
```

Produces an optional local fat jar (not intended for public release).

---

## License

Licensed under the **MIT License**. Copyright (c) 2026 Lou Morel (Canada). See [LICENSE](LICENSE) for full terms.

For bug reports, open an issue with your server version, plugin version, steps to reproduce, and relevant config sections.
