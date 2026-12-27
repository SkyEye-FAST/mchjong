<h1 align="center">
  <img src="common/src/main/resources/assets/mchjong/icon.png" alt="" width="96" height="96"><br>
  MChjong
</h1>

<p align="center">
  <a href="https://github.com/SkyEye-FAST/mchjong/releases"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@2/assets/cozy/available/github_vector.svg" alt="Available on GitHub" height="40"></a>
  <a href="https://modrinth.com/mod/mchjong"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@2/assets/cozy/available/modrinth_vector.svg" alt="Available on Modrinth" height="40"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/mchjong"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@2/assets/cozy/available/curseforge_vector.svg" alt="Available on CurseForge" height="40"></a>
</p>

MChjong (pronounced `/ˌɛm siː ˈdʒɒŋ/` or "エムシージャン", from MC and mahjong) adds mahjong tables to Minecraft for matches with other players or computer opponents. Play at an ordinary mahjong table to handle the tiles yourself, or use an automatic mahjong table to shuffle, deal and draw for you.

![A four-player Riichi mahjong match in seated view, with the tile walls and discards on the table](docs/screenshots/seated-match.png)

## Installation

Choose a supported Minecraft version and loader from the table below. Download the corresponding JAR from [Releases](https://github.com/SkyEye-FAST/mchjong/releases) and place it in the `mods` folder on the server and each client. Fabric installations also require Fabric API.

| Minecraft | Branch | Java runtime | Loaders |
| --- | --- | --- | --- |
| 1.21.1 | `main` | 21 | Fabric, Forge, NeoForge |
| 1.20.1 | `compat/1.20.1` | 17 | Fabric, Forge |
| 26.1.2 | `compat/26.1.2` | 25 | Fabric, NeoForge |

Quilt uses the matching Fabric artifact. For Minecraft 1.21.1, the minimum versions are Fabric Loader 0.16.10 with Fabric API 0.102.0+1.21.1, Forge 52.1.0, and NeoForge 21.1.229.

Experimental Minecraft 26.4.1 builds use Java 25 and are distributed separately as beta downloads on [Modrinth](https://modrinth.com/mod/mchjong/versions) and [CurseForge](https://www.curseforge.com/minecraft/mc-mods/mchjong/files).

Unreleased builds are available as artifacts from [Snapshot CI](https://github.com/SkyEye-FAST/mchjong/actions/workflows/snapshot.yml). See [CHANGELOG.md](CHANGELOG.md) for changes in published and upcoming versions.

## Playing

The Minecraft Advancements screen has four MChjong tabs covering supplies and career milestones, table moments, scoring patterns across all six built-in variants, and high-scoring miracle hands. Career milestones record qualifying play as it happens. Hand, match and career advancements track non-debug matches. For Riichi mahjong, keep other players' hands concealed in the room settings.

### Preparing a mahjong table

The variant determines which tile set you need:

| Variant | Players | Tile set |
| --- | --- | --- |
| Riichi mahjong | 3 or 4 | 108 tiles for three players; 136 tiles for four players |
| Mahjong Competition Rules (MCR) | 4 | 144 tiles, including eight flowers |
| Sichuan mahjong | 4 | 108 suited tiles |
| Taiwanese mahjong | 4 | Pocket preset: 144 tiles with flowers; Southern preset: 136 tiles without flowers |
| Hong Kong mahjong | 4 | 144 tiles with flowers; 136 tiles when the Flowers rule is off |
| Zung Jung mahjong | 4 | 136 tiles without flowers |

The three-player Riichi mahjong set excludes the character tiles numbered two through eight. Every variant requires a complete set with matching material, back color and design in a single mahjong box. The table selects the tiles it needs from that box and leaves spare tiles in storage. The Washizu mahjong preset of Riichi mahjong instead needs three glass tiles of each kind with matching backs in one mahjong box, and a fourth non-glass tile of each kind with the same face design in a second box, which may hold a complete ordinary set.

To make a new set, use a stonecutter to produce blank tiles. Open a held mahjong box, insert matching blank tiles manually or with Fill Tiles into the 45 tile slots (136 or 144 tiles for a complete set), and insert Mahjong Dye into the dye slot. Choose a face preset and select Apply. Printing produces ordinary fives; use Red Dora Dye on individual fives when your chosen Riichi mahjong preset requires red fives. Undo Dye reverses that conversion, while reprinting a complete set restores all its ordinary fives.

Place the mahjong table in a clear 3 x 3 block area with solid support beneath its center. Place stools two blocks from the center on the participating sides, install a cloth, and put the box inside the table. An ordinary mahjong table also needs dice and the starting payment supplies listed by the preparation screen: point sticks for Riichi mahjong, or scoring cards for the other variants. Taiwanese mahjong needs three dice. Craft 24 blank scoring cards from three paper, then mark eight cards with one dye: white for 1 point, green for 8 points, blue for 10 points, yellow for 50 points, red for 100 points or black for a -500-point debt card. Put cards in the supply slots of either box; preset boxes retain their point sticks, so a second box can hold the cards. Washizu mahjong needs no dice at an ordinary mahjong table, but it needs a tile bag, crafted from five wool and one string, in the table storage. The room footer identifies any missing equipment before play can begin. An electronic scorer placed in the storage of an ordinary mahjong table shows each player's points, the round and the tiles remaining in the wall at the center of the table, as on an automatic mahjong table. A box magazine in the storage of an automatic mahjong table adds Box 3 and Box 4, and its Alternate Boxes switch uses the next box with a complete set for the current rules at each new hand, which shortens the deal from about 3 seconds to about 1.

Craft a match monitor to turn a table's public state into redstone signals. Place it directly below the center of the table, or sneak and right-click the table with it and place it within 32 blocks. Right-click the monitor to choose its redstone signal and comparator output. With Create on NeoForge, a display link attached to the monitor can show each player's points, the round and the tiles remaining, or the point changes of the last hand.

### Starting a match

Sit on a stool to join the room. The first human player becomes the host and can choose the variant and rule preset before preparing seats. Riichi mahjong offers Mahjong Soul, Tenhou, M.League, JPML A, WRC and Washizu mahjong presets; only Mahjong Soul and Tenhou provide three-player presets. Washizu mahjong, based on the game in the manga Akagi, is played with glass tiles that every player can see. All tiles are drawn from a hole in the center of an automatic mahjong table, or from a tile bag at an ordinary one. Two teams play a series of hanchan for stakes, and the handbook explains its rules. Its matches do not count toward statistics, leaderboards, advancements or experience, and they do not use external computer opponents or Bot Advice. Sichuan mahjong offers MIL SBR 2025 and T/TFMJ 01-2024 presets, while Taiwanese mahjong offers Pocket and Southern presets.

Edit match settings in the rule editor and select Apply Rules to save them. The rule editors for Riichi mahjong, Sichuan mahjong, Taiwanese mahjong and Hong Kong mahjong also support saving and loading local room rule templates. Wait for confirmation before continuing; Cancel discards edits that have not been submitted. Invite other players or fill empty seats with computer opponents. Once the roster is complete, start seat assignment. Each human player must occupy the assigned stool and select Ready.

![The match setup screen with variant selection, the host and three ready maid companions](docs/screenshots/match-setup.png)

### Playing and leaving the table

On ordinary mahjong tables, use the highlighted tiles and dice to shuffle the tiles, build the walls, deal the starting hands and draw tiles. In Washizu mahjong, put the loose tiles into the tile bag instead, then deal and draw from it. Automatic mahjong tables perform these steps themselves. During play, click a tile in your hand (or select one with the left and right arrow keys and press Enter) to discard it, use the action buttons (or X to pass) for calls and win declarations, and turn off Auto Sort to drag hand tiles into a custom order. At an ordinary mahjong table, or an automatic mahjong table with Physical Payments turned on in its storage, transfer physical point sticks or scoring cards through the side drawers after each hand, using the result screen's point changes as the payment reference (or the drawer's Pay Exact helper when exact denominations are available). Each player who pays with scoring cards starts with 500 points in cards and one reserve debt card. The drawer reference is 500 plus the game score. A debt card counts as -500 points outside the reserve slot. Move the payments by hand and check them against the result screen. Drawers return to their starting contents at the end of the match.

Once a lobby has a host, only room members can use the drawers. If you lower the starting points, remove surplus point sticks before starting the match. The table leaves your supplies in place until it can prepare the exact starting balance for each seat. Free Play uses the actual drawer contents.

![The Riichi mahjong results screen showing the winning hand, han, fu and an 8,000-point mangan](docs/screenshots/hand-results.png)

The view button (default key `V`) switches between seated and immersive play; optional key bindings for Auto Win, No Calls and Auto Discard can also be configured in Minecraft's controls menu. In seated view, drag with the right mouse button to adjust the camera and scroll the mouse wheel to change its distance. Personal Settings lets you choose single- or double-click discards and adjust your display and audio preferences.

![A four-player Riichi mahjong match in immersive view, showing the hands, discards and table display](docs/screenshots/immersive-match.png)

Press Esc to cancel a selection or close the interface, then sneak to stand up. The match pauses while no human player is seated and resumes when a participant returns. Select End Match to finish early. One human participant confirms their own decision; several human participants must all approve. Ending a match early preserves completed hands without scoring the unfinished hand. If no human player returns to a seat for 15 minutes, the paused match ends in the same way and releases its equipment. The timer restarts after a server restart.

Watch matches directly in the world by walking around the table. Right-click a running table for an action-bar hint, or open its lobby before play starts.

### Free play

Choose Free Play as the variant to play at a table that enforces no rules. The host chooses an equipment preset, which comes from a built-in variant preset and determines the tile set, the number of players, the dice, the hand size, the payment supplies and the rules of the mahjong calculator. A Riichi mahjong equipment preset also accepts a set with another red-five count that its rule preset allows. Free play works at ordinary and automatic mahjong tables. It has no computer opponents or move clock, and it records no replays, statistics, leaderboard entries or advancements.

The table only tracks where each tile lies and which side faces up, and every seated player can handle the tiles at any time. Select hand tiles, then use the action buttons or the highlighted tiles to shuffle, build the walls, roll the dice, break the wall, deal the starting hands or take four tiles at a time, draw from either end of the wall, discard upright or sideways, expose flowers, expose a meld, add a tile to a meld, take the last discard, reveal your hand and flip wall tiles. An automatic mahjong table shuffles and builds the walls at the start of the match and after the tiles are collected. The dealer, the round wind and the dealer repeats (honba with a Riichi mahjong preset) are markers that any seated player can change. Undo Last Action and Collect All Tiles need the approval of every other seated player within 30 seconds.

Players pay through the table's drawers, as at an ordinary mahjong table. With point sticks, the drawer screen also has a Riichi Deposits row for the sticks that lie in the middle of the table. A seated player who carries a mahjong calculator can open it from the table; it uses the table's markers and drawer points, and loads the player's hand when the hand forms a valid entry. A match monitor reports a free play match in progress, the dealer and the end of the match, but no turn, win or draw signals.

## Rooms and server settings

Hosts manage their room through Room settings. In Riichi mahjong, they can also enable convenience hints or change hand visibility. Hints estimate remaining copies from the player's hand and public tiles. Built-in computer opponents use those same sources even when the room reveals hands to human players.

Before a match, the host can remove other human members. Removed players can rejoin after the room closes or the server restarts. While a room has human members, changing its cloth or boxes and opening its storage require room membership. Members who step away keep their access.

On ordinary mahjong tables, the host can enable Advance Idle Manual Actions next to Clock Settings. This option is off by default. When enabled, idle players' manual steps are carried out automatically when their clock expires. When disabled, manual steps are untimed and wait for player input.

To invite an online player, use `/mchjong invite <player>`. The invitation lasts 60 seconds and normally requires the recipient to accept within six blocks of the table. An administrator can enable invitation teleportation to let players accept from farther away.

Administrators manage these server-wide permissions in World settings, including invitation teleportation, spectator hand visibility, computer players, replays and custom rules. The values are stored in `<world>/config/mchjong-world.toml`. After editing that file, run `/mchjong world reload` to apply the changes. Turning off custom rules resets custom Sichuan mahjong lobbies to SBR 2025 and custom Taiwanese mahjong lobbies to the preset for their tile set. Players must ready up again. A match in progress keeps its rules until the players return to the lobby. `spectatorHandVisibility` is the only spectator privacy control: it governs concealed hands in Riichi mahjong viewed in the world. Follow Player Visibility uses the room's hand visibility. Other variants conceal private hands during play.

Administrators with permission level 2 can use `/mchjong table close <pos>` to end a match at a loaded table in their current dimension and return its room to the lobby, preserving completed hands. Use `/mchjong table kick <player>` to remove an online member from a loaded room in the lobby; end a running match before removing a member. Protecting tables from being broken is left to claim or protection mods.

### Table debug commands

Permission level 2 grants access to `/mchjong debug`. These settings apply to the running server and reset on restart.

| Command after `/mchjong debug` | Effect |
| --- | --- |
| `autoplay <true\|false>` | Let built-in computer players make decisions for human seats, including at ordinary tables. Seated players can still use their normal controls. |
| `pace <milliseconds>` | Set the minimum delay for automated decisions, from 0 to 720000 milliseconds. Use 0 for the normal pace. |
| `resultDelay <milliseconds>` | Set the automatic hand and match result display time, from 0 to 10000 milliseconds. Use 0 for normal result timing. Players can still advance results with their usual controls. |
| `clock <true\|false>` | Enable or suspend turn-clock countdowns. |
| `unattended <true\|false>` | Continue loaded matches when no human is seated. Human seats need autoplay or another legal response to advance. |
| `seat <player> <pos> [seat]` | Seat an online player, including a Carpet fake player, at a table in the same dimension. Use a world direction or a stool index. Omit the selector for the first free stool or the player's assigned stool. |
| `companions <pos> <owner> [count]` | Create and seat up to three Touhou Little Maid companions owned by the seated player in a mahjong lobby. Omit the count to fill all free stools. |
| `start <pos> [variant] [preset]` | Start a match from the lobby without moving seated participants. The server assigns winds by stool index and fills the other seats with built-in computer players. |
| `botmatch <pos> <variant> [preset]` | Replace the room at a loaded, equipped table and start four built-in computer players. These matches run without seated humans and use the table's normal dealing actions. |
| `seed <long\|off>` | Set the shuffle seed for subsequent walls. Use the same seed, tile stock and hand number to repeat a shuffle. |
| `rig <pos> <scenario>` | Arrange the next wall using the four-player Mahjong Soul preset. The room host gets the prepared hand. When the match has no host, the dealer gets it. |
| `status [pos]` | Show the debug settings and who occupies each physical stool at the selected table or at loaded tables within 24 blocks. |

Use the table center in the current dimension. The stools are south (0), east (1), north (2) and west (3). Use `riichi`, `mcr`, `sichuan`, `taiwan`, `hong_kong` or `zung_jung` for the variant (`start` also accepts `free_play`). Command completion lists the available presets. The default variant and preset for `start` are `riichi` and `mahjong_soul_4`.

Enable autoplay and unattended play to run a match with fake players without opening a screen. Debug maids stay mounted independently of their work schedule and the owner's presence. Close the match with `/mchjong table close <pos>` before removing the staged maids with `/kill @e[tag=mchjong_debug_maid]`.

The wall scenarios are `riichi_tsumo`, `ron`, `pon_kan` and `yakuman`. Queue a scenario before starting a match to use it on the first hand.

Ordinary tables still need their dice and payment supplies. When every seat is automated, the server redistributes the physical supplies if the drawers can represent the required balances with the available denominations. The game always applies the points or scores shown in the result.

### External computer opponents

To use an external Riichi mahjong opponent, first run a compatible bot service such as the [Mortal adapter](https://github.com/SkyEye-FAST/mchjong-mortal-adapter). Point Minecraft at that service by creating `config/mchjong/bot-service.json` in the Minecraft server directory:

```json
{"endpoint": "http://127.0.0.1:8791", "timeout_ms": 10000}
```

Replace the endpoint with the service's address and run `/mchjong bot reload` or `/mchjong world reload` with operator permission. Discovered opponents appear in automatic-table rooms whose player count and rule preset they support. Keep the default scoring-award selection for these opponents. If the service fails, the room displays an error and the affected opponent waits rather than being replaced by a built-in opponent. If discovery fails because the service is unavailable, the server retries automatically.

Set `"advice": true` in the same file to enable the Bot Advice control for seated players when a compatible service bot is available. During an eligible decision, select Bot Advice to highlight the recommended tile or action. The option defaults to false.

## Replays

Open Replays at the table or run `/mchjong replays` to browse matches in which you participated, filter by variant or completion status, or switch to Local Exports to open MChjong JSON exports saved under `<game directory>/replays/mchjong/`. Select a match, then use the hand selector, timeline, keyboard shortcuts (`Space`, arrow keys, `[` and `]`), tile-face preset selector and viewpoint control to review its completed hands. Spectators cannot retrieve another player's replay, and opening a replay does not pause a live match.

The export button saves a file under `<game directory>/replays/mchjong/`. Washizu mahjong uses native replay JSON to preserve glass tiles and stake changes. Other Riichi mahjong presets use Tenhou JSON with the default scoring awards. All other matches use the native format. Native records include the original wall and concealed hands, so sharing an export can reveal information that was hidden during play.

Deleting an entry removes it from your replay list without removing other participants' access or previously exported files. Server administrators should include `<world>/data/mchjong/replays/` in world backups to preserve the archives.

## Statistics and leaderboards

The server keeps statistics for every player who takes part in a match, for each variant and, in Riichi mahjong, for three-player and four-player play separately. They are recorded whether or not the world keeps replays, and are filled once from the replays a world already has. Computer players and maid companions are not counted.

Open Profile in the table lobby, or run `/mchjong profile [player]`, to see a player's placements, recent trend, rates and most frequent scoring patterns. Statistics are visible to everyone on the server. `/mchjong leaderboard [variant] [players]` lists the players with the most matches, the best average placement, the highest first-place and win rates and the largest single win; the placement and rate boards require a minimum number of matches or hands. Include `<world>/data/mchjong/statistics/` in world backups.

## Optional integrations

The experimental Minecraft 26.4 branch includes the Mod Menu integration on Fabric and the JEI and REI integrations on Fabric and NeoForge. NeoForge provides its native Mods settings entry. The table below applies to the release branches.

| Integration | 1.21.1 | 1.20.1 | 26.1.2 |
| --- | --- | --- | --- |
| JEI | Fabric, Forge, NeoForge | Fabric, Forge | Fabric, NeoForge |
| EMI | Fabric, NeoForge | Fabric, Forge | Not included |
| REI | Fabric, NeoForge | Fabric, Forge | Fabric, NeoForge |
| Ponder | Fabric, NeoForge | Fabric, Forge | Not included |
| Patchouli handbook | Fabric, NeoForge | Fabric, Forge | Fabric, NeoForge |
| Mod Menu | Fabric | Fabric | Fabric |
| Create | NeoForge | Fabric, Forge | Not included |
| Touhou Little Maid | Fabric, NeoForge | Fabric, Forge | Fabric, NeoForge |

JEI, EMI and REI display recipes for mahjong supplies. Create adds machine-based production of supplies and table components, printing, dyeing and packing; Fabric installations use Create Fabric. Ponder provides animated equipment and operation tutorials: hover over a supported item and hold the key shown in its tooltip.

Touhou Little Maid adds maid participants to all six built-in variants when the server allows companion players. Fabric installations use Touhou Little Maid: Orihime. To recruit a maid, select her Mahjong task and sit at an equipped table with an empty stool inside her work area during working hours.

Patchouli adds the Mahjong Handbook, which is given once when a player first joins with Patchouli installed. Craft another copy with a book, green dye and a mahjong tile. Rule explanations link to the matching handbook entry. Without Patchouli, standalone explanations remain available and Personal Settings controls the installation recommendation.

Mod Menu adds a personal-settings entry to the Fabric mod list. Forge and NeoForge provide that entry through their native Mods screens. These entries include Personal Settings and Personal Presets and remain available without opening a table screen. Replays are also available through `/mchjong replays`.

## Documentation

[![Snapshot CI](https://github.com/SkyEye-FAST/mchjong/actions/workflows/snapshot.yml/badge.svg?branch=main)](https://github.com/SkyEye-FAST/mchjong/actions/workflows/snapshot.yml) [![Release](https://github.com/SkyEye-FAST/mchjong/actions/workflows/release.yml/badge.svg)](https://github.com/SkyEye-FAST/mchjong/actions/workflows/release.yml)

To add tile designs, recordings or custom scoring awards, see [Custom content](docs/ASSETS.md). To add a mahjong variant from another mod, see [Variant API](docs/VARIANT_API.md). For source builds and contributions, start with [Development](docs/DEVELOPMENT.md) and [AGENTS.md](AGENTS.md). Interface changes follow [UI guidance](docs/UI_STYLE.md), and localization follows [TERMS.md](TERMS.md).

## License and credits

MChjong's code uses [Apache License 2.0](LICENSE). See the [tile artwork notice](presets/tile_faces/NOTICE.md) for artwork licenses and the [rule references](engine/src/main/resources/META-INF/licenses/mchjong-rule-references.md) for the sources of the bundled ancient-yaku example.
