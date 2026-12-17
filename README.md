# TimeShop

A Paper plugin that adds a configurable **Time** currency, passive earning with
AFK support, a chest-GUI shop, admin commands, and a PlaceholderAPI expansion.

Repository: https://github.com/The-MineStar-Network/timeshop

## Requirements

- Paper 26.3 (built against `paper-api 26.3.build.244-stable`)
- Java 25 runtime for the server (bytecode is compiled for Java 21)
- Optional: PlaceholderAPI 2.12.3+ for `%timeshop_time%` placeholders

## Install

1. Put `TimeShop-1.2.0.jar` in the server's `plugins/` folder.
2. Start the server. `plugins/TimeShop/config.yml`, `shop.yml` and `balances.yml`
   are created as needed.
3. Optional: install PlaceholderAPI and restart to register the `timeshop`
   expansion.
4. Grant `timeshop.admin` to staff who should manage the shop and balances.

## Earning

- `earning.interval` chooses how often Time is paid: `SECOND`, `MINUTE` or
  `HOUR` (default `SECOND`).
- The matching rate pair is used: `per-second`, `per-minute` or `per-hour` for
  normal players, and `afk-per-second`, `afk-per-minute` or `afk-per-hour` for
  AFK players. Defaults preserve 1.0 per second and 0.5 per second while AFK.
- Players who have been inactive for `earning.afk-after-seconds` (default 300)
  earn the AFK rate instead of the normal rate.
- Set `earning.afk-after-seconds: 0` to disable AFK detection.
- Permission `timeshop.afk.bypass` (default false) keeps the normal rate for a
  player even while AFK.
- Activity is tracked from movement, chat, commands, interactions, inventory
  clicks and drags, item held/swap/drop.
- Balances are stored per UUID in `plugins/TimeShop/balances.yml` and saved
  periodically (`earning.save-interval-seconds`), on quit, and on shutdown.
- If `balances.yml` cannot be parsed, the file is copied to
  `balances.yml.invalid.bak` and left untouched. Earning, balance changes,
  admin give/take and shop purchases fail closed until it is repaired and the
  server is restarted. Entries that are invalid inside an otherwise readable
  file are treated the same way so the next save cannot erase them.

## Shop

- `/time`, `/timeshop` and `/tshop` open the Time Shop GUI.
- Because `/time` is also a vanilla command, `/time` with no arguments opens the
  shop while `/time <args>` is forwarded to `minecraft:time` so commands such
  as `/time set day` and `/time query gametime` keep working.
- Items are added to the shop in list order starting at slot 1 (top-left).
- Clicking an offer buys `amount` of the item for `price` Time. Purchases
  deliver stacks up to the item's max stack size; any overflow is dropped at
  the player's feet.
- Offers can have limited stock. Stock counts individual item units; a purchase
  subtracts `amount` and refuses the sale when fewer than `amount` remain.
- Offers can have a sale price, an optional sale window, and an optional
  availability window. Expired or not-yet-available offers are hidden from the
  GUI and rejected if a stale GUI tries to buy them.
- Each offer can run console commands after a successful purchase.
- The GUI is read-only: clicks and drags in the shop are cancelled.
- `shop.rows` (1 to 6) controls the GUI size and capacity (`rows * 9`).

### Managing shop items

Admin commands require `timeshop.admin` (default: op).

- `/timeadmin shop add <price> <amount>` adds the item in your main hand as a
  new shop offer. The item's current display name and lore are copied into
  editable `name` and `lore` fields.
- `/timeadmin shop remove <item number>` removes the offer by its 1-based
  number.
- `/timeadmin shop stock <item number> <amount>` sets remaining stock. Use `-1`
  for unlimited.
- `/timeadmin shop list` lists offers with their numbers, prices and amounts.
- `/timeadmin give <player> <amount>` gives Time to an online or cached player.
- `/timeadmin take <player> <amount>` takes Time, clamping the balance at zero.
- `/timeadmin reload` reloads `config.yml` and `shop.yml`.
- `/timeadmin update` downloads and installs a newer jar from the configured
  direct URL, then asks for a server restart.
- `/timeadmin selftest` runs the headless self-test (console or admin).

### Editing `shop.yml`

Every field is editable by hand; run `/timeadmin reload` afterward.

```yaml
items:
  - material: DIAMOND
    id: "00000000-0000-0000-0000-000000000000"
    item: "<base64 of the base item>"
    price: 100.0
    amount: 5
    stock: -1
    name: "&bDiamond"
    lore:
      - "&7A shiny gem."
    price-lore:
      - "&7Cost: &e%price% %time_name%"
    sale-price: 75.0
    sale-start: "2026-12-20T00:00:00Z"
    sale-end: "2026-12-27T00:00:00Z"
    available-start: "2026-12-20T00:00:00Z"
    available-end: "2026-12-31T00:00:00Z"
    buy-commands:
      - "say %player% bought %amount%x %item% for %price%"
```

- `item` is the full base item written by `/timeadmin shop add`; `material` is
  a fallback if `item` is absent.
- `id` is a stable entry id used by open GUIs. It is generated when absent or
  duplicated and is best left alone.
- `price` is the cost in Time; `amount` is the quantity delivered per purchase
  (1 to 64).
- `stock` is individual item units. `-1` means unlimited; `0` is sold out.
- `sale-price` is the discounted price. `sale-start` and `sale-end` are optional
  boundaries for the sale.
- `available-start` and `available-end` are optional boundaries for the whole
  offer. Outside them the offer is hidden and cannot be bought.
- Time values accept ISO-8601 such as `2026-12-20T18:00:00Z`, or the
  `shop.time-format` pattern in `shop.time-zone`.
- `buy-commands` runs as the console after a successful purchase. Supported
  placeholders: `%player%`, `%uuid%`, `%world%`, `%item%`, `%amount%`,
  `%price%`, `%base_price%`, `%balance%`, `%number%`, `%stock%` and
  `%time_name%`.
- `name` and `lore` replace the base item's display name and lore.
- `price-lore` overrides the global `shop.price-lore` list for that item.
- Placeholders in `name`, `lore` and `price-lore`: `%price%`, `%base_price%`,
  `%sale_price%`, `%sale%`, `%sale_ends%`, `%available_until%`, `%stock%`,
  `%sold_out%`, `%amount%`, `%number%`, `%item%` and `%time_name%`.
- Custom item NBT and persistent data components are stored in the base64
  `item` field, so they survive `shop.yml` saves and purchases.
- If `shop.yml` cannot be parsed or its `items` value is not a list, the file is
  copied to `shop.yml.invalid.bak` and the shop loads empty so the bad file is
  not silently lost; shop edits are blocked until it is repaired and reloaded.

## Self updates

`/timeadmin update` downloads a newer jar directly from a configured URL, checks
its SHA-256, validates that it is a TimeShop plugin, backs up the current jar,
and replaces the running plugin file. Restart the server afterward.

```yaml
updates:
  enabled: true
  url: "https://github.com/The-MineStar-Network/timeshop/releases/latest/download/TimeShop.jar"
  checksum-url: "https://github.com/The-MineStar-Network/timeshop/releases/latest/download/TimeShop.jar.sha256"
  sha256: ""
  allow-http: false
  allow-unverified: false
```

- The repository publishes release assets with fixed names, so
  `/releases/latest/download/...` always points at the newest build. Other
  direct jar URLs also work.
- `checksum-url` is used when `sha256` is blank. It reads the first 64-hex token
  from the checksum file, so replacing the jar only requires updating
  `TimeShop.jar.sha256`.
- HTTPS is required unless `allow-http: true`.
- A checksum is required unless `allow-unverified: true`.
- The download is written to a temporary `.tmp` file beside the running plugin
  jar, validated, then moved into place. The previous jar is copied to
  `plugins/TimeShop/backups/`. Temporary files are deleted on failure.
- Updates and the repository URL are prefilled in this build. The first build
  with the updater must be installed manually because older builds do not have
  `/timeadmin update`.

## PlaceholderAPI

Expansion identifier: `timeshop`

| Placeholder                 | Value                                |
| --------------------------- | ------------------------------------ |
| `%timeshop_time%`           | Balance formatted with `currency.format` |
| `%timeshop_balance%`        | Alias for `%timeshop_time%`          |
| `%timeshop_time_raw%`       | Balance with trailing zeros removed  |
| `%timeshop_balance_raw%`    | Alias for `%timeshop_time_raw%`      |
| `%timeshop_currency%`       | Configured currency name             |
| `%timeshop_currency_name%`  | Alias for `%timeshop_currency%`      |

## Configuration highlights

`config.yml` controls:

- `currency.name`, `currency.starting-balance`, `currency.decimals`,
  `currency.format`
- `earning.interval`, `earning.per-second`, `earning.per-minute`,
  `earning.per-hour`, `earning.afk-per-second`, `earning.afk-per-minute`,
  `earning.afk-per-hour`, `earning.afk-after-seconds`,
  `earning.save-interval-seconds`
- `shop.rows`, `shop.title`, `shop.price-lore`, `shop.sale-lore`,
  `shop.available-until-lore`, `shop.sold-out-lore`,
  `shop.unlimited-stock-text`, `shop.sold-out-text`, `shop.time-format`,
  `shop.time-zone`
- `updates.enabled`, `updates.url`, `updates.checksum-url`,
  `updates.sha256`, `updates.allow-http`, `updates.allow-unverified`
- All player and admin messages under `messages`

Colors use `&` codes or `&#rrggbb` hex colors.

## Verified

- Built with JDK 25 targeting Java 21 against Paper API `26.3.build.244-stable`.
- Loaded on Paper 26.3 build 244 with PlaceholderAPI 2.12.3; `/plugins` listed
  `TimeShop 1.2.0`, and the `timeshop` expansion registered successfully.
- `timeadmin selftest` printed `[SELFTEST] PASS` with 169 checks: config keys and
  messages, per-second and AFK earning rates, AFK bypass, balance add/remove and
  zero clamp, formatting, PlaceholderAPI placeholders, shop add/list/remove,
  editable name/lore and global or per-item price lore, shop.yml persistence,
  reload waiting for pending saves, malformed-file backup and no-overwrite
  recovery for both YAML files, fail-closed balance and purchase paths, quoted
  numeric balances, GUI opening and entry-id mapping, purchase click, removed
  and shifted stale-GUI behavior, insufficient balance, and admin permission
  gating. It also covers update checksum validation, prerelease version
  ordering, invalid-class jar rejection, backup, install and up-to-date paths;
  the live URL is not called during the test. Advanced shop tests cover limited
  stock, sale windows, availability windows, console buy commands and custom
  NBT preservation through save, reload and purchase.
- Re-ran the self-test with `earning.interval: MINUTE` and per-minute rates
  2.0/0.25; `[SELFTEST] PASS` again. `verification.log` contains the
  default-second and alternate-minute runs.
- Console bare `/time` and `/tshop` routed to the plugin command aliases,
  `/time query gametime` reached vanilla `minecraft:time`, and `/timeadmin
  reload` succeeded on the live server.

## Build

```bash
JAVA_HOME=/home/hraspberrypi/tools/jdk-25.0.5+8 \
/home/hraspberrypi/antciv-build/maven/bin/mvn -DskipTests clean package
```

The jar is written to `target/TimeShop-1.2.0.jar`.

## Source layout

- `src/main/java/com/leonemc/timeshop/TimeShopPlugin.java` - lifecycle and tasks
- `src/main/java/com/leonemc/timeshop/TimeManager.java` - balances, earning, persistence
- `src/main/java/com/leonemc/timeshop/AfkManager.java` - AFK activity tracking
- `src/main/java/com/leonemc/timeshop/ActivityListener.java` - activity events
- `src/main/java/com/leonemc/timeshop/TimeShopCommand.java` - `/time`, `/timeshop`, `/tshop`
- `src/main/java/com/leonemc/timeshop/TimeAdminCommand.java` - `/timeadmin`
- `src/main/java/com/leonemc/timeshop/ShopManager.java` - shop entries, GUI, purchases
- `src/main/java/com/leonemc/timeshop/ShopEntry.java` - editable shop offer model
- `src/main/java/com/leonemc/timeshop/ShopInventoryHolder.java` - shop GUI holder
- `src/main/java/com/leonemc/timeshop/ShopListener.java` - shop clicks and drags
- `src/main/java/com/leonemc/timeshop/TimeShopExpansion.java` - PlaceholderAPI hook
- `src/main/java/com/leonemc/timeshop/UpdateManager.java` - `/timeadmin update`
- `src/main/java/com/leonemc/timeshop/Text.java` - legacy color parsing
- `src/main/java/com/leonemc/timeshop/SelfTest.java` - console self-test
- `src/main/resources/plugin.yml`, `config.yml`, `shop.yml`
