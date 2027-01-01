# Changelog

All notable changes to MChjong are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.15.2] - 2027-01-01

### Added

- Outline the tiles of the same kind on the table while the pointer is over a tile in the player's own hand, in both table views of every variant and free play. The outline covers discards, melds, extracted tiles and face-up wall tiles, and red fives match the ordinary fives of their suit. Highlight Matching Tiles in Personal Settings turns it off separately from Highlight Action Tiles.

### Fixed

- Show the chosen Taiwanese preset in the Mahjong Calculator's rules list instead of always the first one, and name the preset when a table uses it unchanged.
- Hide the deposit box, which showed counts of -1, in replays of variants without repeat counters and riichi sticks.
- Keep the point sticks and scoring cards in the drawers until the players return to the lobby, so the last hand of a match can also be paid by hand.
- Keep the last call and the page button apart when a Washizu mahjong player who can ask a bot for advice has more than one page of calls.
- Show the Draw button to Sichuan mahjong players who use Immersive View at an ordinary table. Until now they had to switch to Seated View to take a tile.
- Show the tile of a robbable kong in the Immersive View of the Chinese mahjong variants.
- Lay hands that are not revealed face down at the end of a hand instead of showing blank tiles.
- Log a damaged preset archive once instead of every second, and retry it less often until the file changes.
- Describe in the Mahjong Manual how ready is declared in Taiwanese mahjong: each button names the tile that it discards at once.
- Take back held point sticks when split stacks fill every slot of the drawers. Closing the drawers then caused an error. Double-clicking a stick in a match now gathers only sticks of the same drawer, and in the lobby it no longer mixes the table's sticks with the player's own.
- Show the points of the best Zung Jung mahjong win in player profiles instead of 0 points.
- Tell Sichuan mahjong players at an ordinary table to take a tile from the wall instead of to wait.
- Stop highlighting every discard in replays of Sichuan mahjong and Taiwanese mahjong, which do not record whether a discard was just drawn.
- Mark the tile that is drawn next in the wall of MCR and Sichuan mahjong replays instead of a tile elsewhere in the wall.
- Count ura dora in the calculator's scoring details only for a closed hand, and name a Hong Kong mahjong win by flowers as such.
- Accept the position of any block of a table in `/mchjong table close`.
- Sort the hand in replays of Taiwanese mahjong instead of showing the tiles in the order they were drawn.
- Keep a call on every page, and the upper rows of buttons clear of the glass hand, when a narrow window splits the Washizu mahjong calls into pages.

## [0.15.1] - 2026-12-27

### Changed

- Redraw the scoring chart icon and built-in riichi-stick textures, add dedicated textures for the table console and result explanation mark, and load built-in tile-face atlases and dyed cloth surfaces on demand.

## [0.15.0] - 2026-12-27

### Added

- Add the Washizu mahjong preset to Riichi mahjong, based on the game in the manga Akagi. Three of the four tiles of each kind are glass and visible to every player and spectator, and the faces of the glass tiles in other players' hands are also projected onto the table in front of those hands. An automatic mahjong table deals and draws all tiles from a hole in its center. At an ordinary mahjong table the players put the tiles into a tile bag, a new item for the table storage, and deal and draw from it by hand. A hand without a win ends in an exhaustive draw after 70 discards. A challenger team and a defender team, each a captain and a partner in fixed seats, play a series of 1 to 6 hanchan for stakes. Direct payments between the captains and the captains' score gap at the end of each hanchan reduce the paying team's stake, and a team whose stake runs out loses the series. A series continues after short disconnects and world reloads, and replays record its stake changes. The table needs a box of glass tiles and a matching non-glass fourth tile of each kind. Built-in computer players act as teams, and Washizu mahjong matches do not count toward statistics, leaderboards, advancements or experience.
- Add `TableSession.requiresGlassSet()` and `TableSession.fixedSeats()` to the Variant API, through which a session can require a set of glass and opaque tiles, and keep every participant on their current stool instead of shuffling winds. Add `ManualHandling.Host.buildsWall()`, which lets a variant deal by hand without building a wall. Add `ClientVariantDefinition.seatRole()`, which shows a seat's role in the lobby in place of the drawn wind, and the Washizu mahjong stakes of a hand as `TableResultState.washizu()`.
- Let Personal Settings hide the seat cards, the round status panel and the Washizu mahjong team roles, each with its own switch on the Information page.
- Let players throw mahjong tiles like snowballs. A thrown tile deals 1 damage with knockback and then drops as an item where it lands, keeping its face and material. Tiles thrown in Creative mode do not drop.
- Add a wall-mounted Riichi mahjong scoring chart (`mchjong:scoring_chart`) with one classic dark-oak frame and four selectable sizes (`2x1`, `2x2`, `3x2` default, and `4x3`). Right-clicking a hung chart or using the item in the air opens a close-up table viewer with a Kiriage Mangan toggle, hover breakdowns, and a handbook link. Supplement the Mahjong Handbook with complete Riichi mahjong nondealer and dealer scoring tables and a scoring chart equipment entry.

### Changed

- Refine the text of all four languages. Remove redundant and ornate phrasing, correct misused terms, follow the punctuation of the vanilla language files, with colons only between a label and its value and no final period in advancement descriptions and single-sentence messages, and shorten English labels that did not fit their controls. Fit Nagashi Mangan on one handbook page, remove duplicate MCR pattern-list introductions and state how Last Tile Claim differs from Last Tile Draw in MCR.
- Move the experimental beta downloads from Minecraft 26.4 to 26.4.1. They now show mahjong supply recipes in REI as well as in JEI, which must be version 32.5.0.17 or later.

### Fixed

- Restrict payment drawers to members once a lobby has a host. Preserve item components during lobby transfers and refuse to start a fixed-balance match with surplus payment supplies.
- Load and validate replay files in the background and build Riichi mahjong timelines in one pass. Keep the selected winner when switching result pages and ignore clicks on hidden results and unrevealed scoring patterns.
- Include undyed blank tiles among the inputs shown for dye recipes in recipe browsers.
- End an MCR hand when the last tile is a flower, preserve legal Sichuan mahjong saves after a concealed kong before the first discard, and defer a Hong Kong mahjong nondealer's opening seven-flower win until their first draw. Clear the previous drawn tile while waiting for a Riichi mahjong replacement.
- When a world disallows custom rules, Sichuan mahjong and Taiwanese mahjong lobbies now return to a built-in preset and clear players' ready status. Matches already in progress keep their rules until the players return to the lobby.
- Name the last-tile option of the hand calculator after the scoring pattern of the selected variant and winning method, such as Last Tile Claim for an MCR win on the final discard, instead of Last Tile of the Wall for every win.
- Describe wins on another player's tile in the words of the variant in MCR and Taiwanese mahjong, name robbed kongs in the calculator's scoring details, and count points as `分` outside Riichi mahjong in Chinese.
- Widen the add-bot buttons in the lobby to fit their label, and use the short dora labels in the calculator when the full ones do not fit.
- Check a saved Riichi mahjong rule template against its own Red Fives setting before loading it, not against the rules being edited.
- Let Restore Defaults on the Riichi mahjong rules screen pick a Red Fives setting the table's box can supply, and let the player-count buttons open any preset the table can supply.
- Play the tile draw sound for the replacement tile after a concealed kan, an added kan or a North on an automatic mahjong table.
- Show the called meld on Chi and Pon buttons in Riichi mahjong Immersive View when Show Tiles on Action Buttons is on and the button has room for it.

## [0.14.1] - 2026-12-15

### Fixed

- Show the points first and one yakuman grade in the mahjong calculator. Keep the hand's separate han and fu breakdown when it applies, and avoid repeating the yakuman grade on scoring receipts.
- Show current-hand riichi sticks on the immersive table display. After a draw, keep carried deposits in the HUD counter without leaving physical sticks on the table.
- Fit more tile-face and tile-back presets in the mahjong box before showing another page.
- Avoid unnecessary pages in room settings, invitations, templates, personal presets, leaderboard lists and rule help. Keep focus on a usable control when a page changes.
- With Touhou Little Maid, maids approach the nearest reachable free mahjong stool during work. They yield to other tasks when interrupted, leave a seat available for the first human player, and do not rejoin a room after its host removes them.
- With Create on NeoForge, show ordinary machine recipes in their processing categories in JEI, EMI and REI. Reserve the Mahjong Workshop for printing 144 mahjong tiles, which needs a custom display to keep the stacks separate.

## [0.14.0] - 2026-12-15

### Added

- Add Free Play, a variant for ordinary and automatic mahjong tables that enforces no rules. Players handle the tiles themselves with the equipment of a built-in variant preset, change the dealer, round wind and dealer repeats as table markers, undo the last action or collect all tiles with everyone's approval, pay through the drawers and score hands with a mahjong calculator.
- Add `VariantDefinition.freePlayProfiles()` and `FreePlayProfile` to the Variant API, through which a variant offers its presets as Free Play equipment presets.
- Add Ponder scenes for the automatic mahjong table and the match monitor, and, with Create on NeoForge, for producing the table components and showing a match on a display board through a display link.
- With Create on NeoForge, a display link attached to a match monitor can show each player's points, the round and the tiles remaining, the point changes of the last hand, the tiles remaining in the wall or the number of seated players.
- Add each seat's points to `TableSignals` and a round caption to `TablePayloadVariants.Variant` in the Variant API.
- With Create on NeoForge, assemble shuffling mechanisms and electronic scorers by sequenced assembly, compact tile elevators, box magazines and match monitors in a basin, and make a mahjong calculator by deploying a mahjong tile onto an electronic scorer. Except for the shuffling mechanism, these machine recipes need less copper or iron than crafting.
- Add the deal duration to the Variant API: `TableSession.configureDeal()`, `TableSession.dealTicks()`, `TableRoomView.dealTicks()`, and the helpers `TableSession.beginDeal()` and `TableSession.tickDeal()`.
- Add the box magazine, which gives an automatic mahjong table two more box slots, and the Alternate Boxes switch in its storage, which uses the next box with a complete set for the current rules at each new hand and deals it in about 1 second instead of 3.
- Add the match monitor, which reads the public state of the mahjong table above it or of a table linked within 32 blocks. It powers redstone while a match is in progress, while a chosen seat must act or is the dealer, or as a pulse when a seat wins, a hand is drawn or the match ends, and gives comparators the tiles remaining in the wall or the number of seated players.
- Add `TableSession.signals()` and `TableSignals` to the Variant API.
- Add Physical Payments to the storage of automatic mahjong tables. With it on, players settle each hand with point sticks or scoring cards from the table's drawers, as at an ordinary mahjong table, while the table still handles the tiles.
- Add the shuffling mechanism, tile elevator and electronic scorer, which now craft the automatic mahjong table upgrade. An electronic scorer placed in the storage of an ordinary mahjong table shows each player's points, the round and the tiles remaining in the wall at the center of the table, as on an automatic mahjong table.
- Add 112 Minecraft advancements across four tabs (Getting Started, Table Tales, Hand Collection and Miracle Hands) covering supplies, career milestones, table moments, scoring patterns across all six built-in variants, and top-tier limit hands. Debug matches and Riichi mahjong rooms that reveal other players' hands do not count toward hand, match or career advancements.
- Add the mahjong calculator, a craftable item that shows the waits or the full score of a hand entered for any of the six built-in variants, including every player's point change. A hand that is not ready shows its distance from a ready hand and its improving tiles, a hand holding one tile too many compares every discard, and Riichi mahjong scores also list their fu and what one more han would pay. A point-difference table lists the smallest win that overtakes each player ahead, on that player's discard, on another player's discard or by self-draw, from points entered or loaded from the table. Settlement screens and the replay viewer open a winning hand in it. During a hand it opens only in rooms with Convenience Hints enabled, where a table button loads the player's current hand and leaves the tiles they can see out of every remaining count.
- Offer the Convenience Hints room setting at MCR, Sichuan mahjong, Taiwanese mahjong, Hong Kong mahjong and Zung Jung mahjong tables, showing the waits of the player's ready hand and their unseen copies as at Riichi mahjong tables.
- Add `TableSession.handInPlay()` to the Variant API, and implement the Convenience Hints room setting in the base session for variants whose definition supports it.

### Changed

- Turn and countdown cues use short recorded knocks and clock ticks at their original pitch. Score, limit and match-end cues use a card turn, a bell and a gong instead of layered tones or jingles.
- Tile draws now sound lighter than discards, and calls and kongs have distinct clusters of clacks instead of a repeated wooden note.
- Add item descriptions to table components and unlinked match monitors, shorten Ponder scene captions across keyframes, and show bound keys and item highlights in the Mahjong Handbook's equipment and playing entries.
- Taiwanese mahjong computer players evaluate discards and kong replacements faster and allocate less memory. Scoring now counts each distinct hand decomposition once.
- `TablePayloadVariants.Variant.project` now receives a `TablePayloadVariants.Projection` with the viewer and table context.
- Publish `top.skyeyefast:mchjong-engine` to Maven Central under the MChjong version `x.y.z` without a `+<Minecraft version>` suffix.
- At automatic mahjong tables of every variant, computer players and move clocks now wait for the deal at the start of each hand, as at Riichi mahjong tables.
- Automatic mahjong tables now raise the walls of every variant out of lift openings in the cloth at the start of each hand, and their base shows the four lift arms.
- MChjong items now appear only on their own creative inventory tab, marked by a Red Dragon tile, instead of also in Functional Blocks.
- Scoring cards are redrawn with a band in their dye color, key-fret corners and bolder numerals.
- Personal Settings, Yaku Selection and the Riichi mahjong and Sichuan mahjong rules screens show their switches as check items side by side, so the Information settings, the yaku list and the rule categories need far fewer pages. Groups of seven or more check items, on these screens and in the calculator, are aligned in columns. Rules screens with categories keep one panel height across categories.

### Fixed

- Replay controls stay clear of the indicators, deposits, opposite player and added kan tiles when the window is narrow or the viewpoint changes.
- The Riichi mahjong calculator preserves Suukantsu liability in results and replays even when the fourth kan upgrades an earlier pon.
- On small screens, the replay wall and round list leave the playback and hand controls visible. The wall button also shows the tile legend.
- In Taiwanese mahjong, the calculator's point-difference table charges the correct player for a seven-flower win and counts a winning replacement hand separately under the same tai limit.
- In Sichuan mahjong, the standings calculator now includes transferred kong payments when a player wins on a discard after a kong and splits those payments among multiple winners.
- The server replay filter lists only variants available on the server. Local replays still use all installed variants.
- The rule editor now shows changes to custom scoring awards after a data-pack reload even when the room is idle.
- If the host disconnects while the final standings await a return to the lobby, another seated player takes over. An abandoned table becomes available again after 15 minutes without losing the replay.
- Replays keep their last update time if the server clock moves back, so a resumed match can still be saved and loaded.
- The mahjong calculator preserves the conditions of a Riichi mahjong win when opened from hand results or a replay, even when a custom yaku replaces a standard one in the score breakdown.
- In Hong Kong mahjong, the calculator charges the liable player for a self-drawn win instead of splitting the payment among all three opponents in the standings.
- A deleted replay stays deleted when a suspended match resumes more than 30 days later.
- Reject variant names longer than 64 characters when a mod declares them instead of failing when a player joins.
- In Riichi mahjong, a triplet of terminals or honors completed by ron on a two-pair wait counts 4 fu instead of 6, so such a hand no longer rounds up to 10 fu more than it is worth.
- After an archive write fails, the server waits a minute before retrying an unchanged replay from a removed table.
- Retrying a replay save no longer restores deleted replays or replaces newer hands with an older snapshot.
- The mahjong calculator rejects a win by robbing a kong if another copy of the winning tile is already in the winner's hand, melds, extracted North tiles or dora indicators.
- Players can list and open replays that contain large custom scoring award definitions.
- Restore the item models for the shuffling mechanism, tile elevator, electronic scorer, box magazine and match monitor on Minecraft 26.1.2 and 26.4. On Minecraft 26.4, match monitors now follow the same explosion drop rules as mahjong tables.
- Close the lobby screen of every mahjong variant when the mahjong table is removed or the player moves out of reach, close the MCR, Sichuan mahjong and Zung Jung mahjong rules screens when the mahjong table is removed or changes to another mahjong variant, and change the Cancel button on the Hong Kong mahjong rules screen to Back after a rejected rules proposal.
- A mahjong table whose saved match cannot reserve its payment supplies after loading now ends that match instead of crashing the server.
- A mahjong table whose saved match has lost its cloth or a complete tile set now ends that match, so players can replace the equipment, instead of staying locked.
- Sticks or scoring cards still held when a player closes a mahjong table's drawers return to the drawer they were taken from instead of joining a matching stack in another player's drawer, and a bust stick or debt card taken from its reserve slot returns there instead of counting against the player's points. During a match, a player can no longer put a bust stick or debt card into another player's drawer.
- In immersive view at a three-player Riichi mahjong table, a claimed tile lies sideways toward the player who discarded it as that player is shown, instead of toward the empty side of the table.
- In immersive view, the drawer button stands below the right-hand player's seat card at every mahjong table, so it no longer covers the dora indicators at a Riichi mahjong table with physical payments.
- In immersive view, action buttons stay to the right of the player's own seat card: when many actions are offered, they narrow and then wrap into further rows instead of covering the card or running off the screen.
- The Mahjong Workshop Ponder scenes name Create's machines by their current full names in all four languages.
- The Mahjong Workshop category in EMI and REI shows each step, machine and repeat count of a sequenced assembly, and lists a recipe under every item its ingredient accepts.
- Taiwanese mahjong scores above about 2.1 billion points no longer crash the server when a table settles its drawers automatically or reports a seat's points.
- Long recipe titles in the Mahjong Workshop category of recipe viewers are no longer cut off.
- Mark the box that the table actually uses as In Use in the table storage when the table is set to a game other than Riichi mahjong.
- List the scoring of a Riichi mahjong replay as the live settlement does, in the same yaku order and with separate Dora, Red Dora, North Dora and Ura Dora rows that show their han.
- Show an MCR hand's points without a second "Total" label on the settlement receipt and the profile's best win.
- Count the unseen copies in the Chinese waits hint with the tile counter 张/張 instead of 枚.
- Keep the room's Convenience Hints setting when `/mchjong debug start` starts a match from the lobby.
- A selected choice that cannot be changed, such as a rule on the rules screen of a player who is not the host, now looks disabled instead of available.

## [0.13.1] - 2026-12-09

### Fixed

- Scale the immersive table's center console text and side seat labels to fit inside the inner panel without overlapping.
- Position widget and HUD tooltips in screen coordinates over scaled table, settlement and replay canvases.
- Tile seamless material surface textures directly instead of through the GUI sprite atlas, removing vertical atlas seams on buttons.
- Handle mouse-bound shortcuts on live tables, allow unconsumed clicks over Riichi mahjong widgets to trigger mouse shortcuts, and handle the view-toggle shortcut on settlement screens.
- Guard dropdown menus without an unavailability callback so clicking a read-only entry does not crash the client.
- Play the winning voice callout for every new winner in Sichuan mahjong when multiple players win on the same discard.
- Verify full destination drawer capacity before moving point sticks or scoring cards in exact-change payments, and prune unreceivable source stacks before solving so valid combinations are not missed.
- Keep playing back 0.12.0 Sichuan mahjong replays recorded under the older active-flower-pig exhaustive-draw ruling.
- Truncate long companion names consistently when creating replay participants and validating saved rosters so matches with names longer than 128 characters can start and reload.
- Persist the pending opening seed of a manual MCR hand across saves made before the dice are rolled.
- Enforce the 8 MB table save limit per serialized session state instead of across queued replay histories.
- Support numeric and boolean map keys when decoding with `StrictJson`.
- Write replay indexes for all human participants before enforcing per-player retention, remove unreferenced replay archives when the last visible copy is deleted, and keep deletion markers intact when ongoing matches are evicted.
- Journal pending completed replays to world storage when a table is removed, and flush replays immediately after Chinese-family table actions.
- Scan all local native replay headers off the client thread and keep active scans running while filter dropdowns are open.
- Export Tenhou replays to `.tenhou.json` files so exporting a locally opened native replay does not overwrite it.
- Abort rule template saves and deletions when the saved template file is unreadable or would drop or merge entries, instead of overwriting the file.
- Allow custom tile-back and riichi-stick preset archives to override built-in IDs added after 0.12.0, keeping custom labels, textures and stick models ahead of those built-ins without duplicating dropdown entries.
- Retry transient preset archive read failures and isolate client hot reloads and directory monitors per preset category so an invalid archive does not interrupt unrelated voice playback.
- Enforce the client's entry-count and uncompressed-size limits when building server preset bundles.

## [0.13.0] - 2026-12-08

### Added

- Add configurable key bindings (`V` to toggle view, `X` to pass, plus optional auto-win/no-calls/auto-discard bindings), dynamic shortcut tooltips, a Key Binds button in Personal Settings, and arrow-key/`Enter` hand tile selection at live mahjong tables.
- Add client-side saved room rule templates for Riichi, Sichuan, Taiwan and Hong Kong mahjong room settings.
- Add an exact-change quick-pay helper to point-stick and scoring-card drawers, and a quick-fill button to transfer matching mahjong tiles from player inventory into a mahjong box.
- Add turn-clock countdown ticks, recorded voice callouts and client-side manual hand sorting with drag reordering to Chinese mahjong tables.
- Add keyboard shortcuts and a tile-face preset selector to the replay viewer, variant and completion filters to the replay browser, and local browsing for exported native replay files.
- Add a Bot Advice control that highlights a compatible external bot's recommended tile or action in Riichi mahjong.
- Add `/mchjong bot reload` and reload the Bot Service configuration with `/mchjong world reload`.
- Add the plum blossom, ancient coin, double lozenge, key fret and diamond tile backs, and the ivory, red lacquer, black lacquer, jade and copper chain riichi sticks to the built-in presets.
- Add dropdown choices to `RoomLobby.Option` in the Variant API.
- Enable Touhou Little Maid companions and the `debug companions` command in all six built-in variants.
- Add `TableSession.canAddCompanion()`, `changeTableMode()` and `restoreManualTimeout()` to the Variant API, and implement manual timeout configuration in the base session.

### Changed

- Replace the synthesized table sound effects with processed CC0 sampled recordings, multiple variations for physical table actions, subtle per-hit pitch variation, and rising countdown ticks.
- Use each variant's matching regional tile-face preset by default when opening a replay.
- Reload shared preset archives in the background and download only categories the client has not cached.
- Retry Bot Service discovery after temporary failures, with delays capped at one minute.
- Draw interface panels, buttons, receipts and seals with felt, wood, bone, jade, brass, lacquer and paper textures, and show the point changes of a hand as player plaques at their seats over the table, with arrows from each payer to the receiver.
- Choose presets, hand visibility, panel text, statistics variants, leaderboard categories and other single values from dropdown lists instead of separate screens or rows of tabs, and keep panel contents clear of the frame.
- Set hand visibility and open hands for Riichi mahjong rooms in the room settings instead of a separate hand display screen.

## [0.12.1] - 2026-12-05

### Added

- Add `TableSession.seatingStage()` to the Variant API.

### Changed

- Lower the minimum versions of Forge, NeoForge and optional integrations including JEI, Create and Patchouli, and declare the supported Fabric API minimum.
- Show cached or asynchronously resolved player skins in offline portraits on profiles, leaderboards, tables and replays.
- Use a compact indicator and deposit panel in replays, and scale long names on immersive seat plates to fit.
- Cap stored replays at 200 per player, clear deletion markers once completed matches are removed for all participants or after 30 days without a replay, and combine replay and statistics chunked transfers into one packet.
- Offload replay reads, writes, and uncached profile reads onto the statistics worker thread, cache per-player replay index headers, keep only compact summary counters in the server statistics index, and avoid resending unchanged table views or rechecking unchanged equipment every tick.

### Fixed

- In Riichi mahjong, assign Big Three Dragons and Big Four Winds liability only to the player who fed the completing dragon or wind set.
- In Sichuan mahjong, no longer rule a player an active flower pig after a kong forces a void-suit draw that the player then discards.
- Shuffle every hand from a fresh secure random seed, so walls cannot be predicted from earlier replays, and record the real Riichi mahjong wall in replays when debug seeds or rigged walls are used.
- Ignore table requests from players who may not use the table instead of rebuilding and resending the table, and limit bot advice requests to one every half second per player.
- Set aside an unreadable statistics archive instead of stopping statistics for the whole server, and keep the server starting when a server preset archive is invalid.
- Keep the other client table settings when one saved setting cannot be read.
- Let the host change the variant while experience is still owed to an offline player; that experience is no longer awarded.
- Reduce rendering work for tables of Chinese-family variants and for computer player portraits, and retry a failed skin lookup after a minute.
- On Minecraft 1.20.1, connect Patchouli, Touhou Little Maid seats and Ponder scenes on Forge, show the Create workshop Ponder scenes on both loaders when Create is installed, move scoring cards into a mahjong box with Shift-click, show scoring-card markings in recipe viewers, and let broken oak or white furniture stack with crafted furniture again.
- On Minecraft 26.1.2, drop a broken table's boxes, cloth, point sticks and riichi deposit instead of deleting them, name pale oak mahjong tables in every language, and keep a table's other items in their slots when one saved item cannot be read.

## [0.12.0] - 2026-12-05

### Added

- Let client add-ons request a seated player's recorded Riichi mahjong position or advice from a compatible server bot when the server enables bot advice.
- Show the other players' points as differences from your own while you hold the left mouse button on an empty part of the table, in blue for a lead and red for a deficit.

### Changed

- Hold winning-hand details after the readout in every variant, then open the point changes automatically. Show players at their table seats with their current ranks and arrows from each payer to each receiver.
- After an exhaustive draw in Riichi mahjong, reveal the ready hands on the table with their waits floating above them before the settlement opens on the point changes, and hide the melds of players who are not ready in the settlement.
- At a Sichuan mahjong exhaustive draw, show the waits of each ready hand on the settlement's hand page, as in Riichi mahjong.
- Show a Riichi mahjong winner's hand points in the settlement's large points, with honba and riichi deposit points listed separately below them.
- Circle the explanation marks beside settlement scoring rows, and add a Result Explanation Marks option to hide them.
- Texture the back and body layers on the sides of tiles in the immersive view, in interface tiles with visible thickness and on dyed tile backs in the world.

### Fixed

- Keep lobby variant labels visible and clip and fade sliding player rows within their panels.
- Space enlarged Riichi mahjong rivers in the immersive view from the scaled tile width so adjacent corners do not overlap, and align top-left dora indicator tiles flush without gaps.
- Give furniture shadow block models explicit face UVs within the wood sprite so oversized table cuboids do not sample neighboring block-atlas textures, expand table renderer bounding boxes across the full 3x3 table footprint on NeoForge and Forge to prevent view-angle culling, and pre-register dyed table-cloth textures during client resource reload instead of inside render-state setup.
- Draw a discarded tile above every hand throughout its flight to the river in the immersive view, instead of beneath the player's own hand or behind the opposite player's hand.
- Draw dora indicators and face-down indicator slots with the table's tile material and back color, so hidden indicators no longer look like white dragons.
- Size the round caption on the immersive console of Chinese variants to the console face so it stays legible at small window sizes.
- Cancel the tile selection together with a hand drag when Esc is pressed in Riichi mahjong.
- Keep updates from other nearby tables from cutting off voice recordings and skipping the dora announcements of a Riichi mahjong settlement.

## [0.11.0] - 2026-12-04

### Added

- Add Hong Kong mahjong: the Hong Kong Mahjong Association's general rules with a three-faan minimum, a ten-faan limit and liability payments, four players with 144 tiles including flowers or 136 tiles without them, sixteen-hand matches paid with scoring cards, built-in computer players, manual tile handling at ordinary tables, replays, statistics and a handbook chapter.
- Add Zung Jung mahjong: Alan Kwan's standard v3.3 scoring with 44 patterns, four players with 136 tiles and no flowers, sixteen-hand matches paid with scoring cards, built-in computer players, manual tile handling at ordinary tables, replays, statistics and a handbook chapter.
- Add an experimental API for other mods to add mahjong variants, described in the Variant API guide, with the engine published on Maven Central to compile against. MChjong discovers their variant modules at startup and disconnects a client that lacks a variant the server uses. When a variant's mod is removed, its statistics and replays are kept but hidden, the other records remain usable, and tables in a match of that variant return to the lobby.
- Add operator commands for autoplay, decision and result timing, unattended play, deterministic shuffles, prepared Riichi mahjong walls, computer-only matches, and seating players and maid companions before starting a match in place.
- Keep per-player statistics for every variant on the server, filled once from existing replays, with a profile page and server-wide leaderboards opened from the lobby or with `/mchjong profile` and `/mchjong leaderboard`.

### Changed

- Refine the built-in Riichi mahjong computer player heuristics with unseen-tile wait-risk decomposition, connected-shape and dora-adjacency tiebreakers, closed-hand opening discipline, opportunity-weighted wait and ippatsu evaluation, kan indicator externalities and placement-aware endgame decisions. In three-player Riichi mahjong, evaluate distant hands faster, preserve connected shapes and account for the extra draw from North extraction.
- Save replays and tables in a format that earlier versions of MChjong cannot open. Replays and tables saved by earlier versions remain readable.
- Size the tiles of each variant after the tile sets used on real automatic tables, and fit hands, walls, rivers and melds to the new sizes.
- Give each table sound effect its own subtitle written like the vanilla subtitles of each language, instead of reusing action labels and terms such as the former Chinese wording for placing called tiles.
- Redesign the interface after the table: screens are felt in a wooden frame, controls are tiles with the primary action in brass and destructive actions in lacquer red, chosen rules and pages are turned face up, and results show the hand's tiles side by side, the scoring rows on a receipt, the points in large figures and the hand grade as a seal.
- Show maid companions with the face of their current model, and title the table's storage screen with the table's name.
- Remove the instruction lines from the lobby, the table and the results, together with the personal setting that showed them.
- Rework the immersive view: larger tiles, each seat as a small portrait with its name beside that player's hand and the opposite seat above the far wall, your own melds, flowers and North tiles lying face up in the row of your hand, points along the console, the indicators and deposits in a corner box, the quick toggles on the left edge, and controls and results at exactly the seated size at every window size.
- Add the Display Panel Text setting for the immersive table and replays. Facing You keeps the round and remaining tile count on the display panel and shows each seat's wind or status and points on its card, with a second line for the side seats.
- Turn the viewer's own standing hand toward the camera in the seated view for every variant, while other players still see it upright.
- Remove the tile counts and status lines such as the current turn from the seat tooltips, together with the display setting for the counts.
- Show a button's label as its tooltip only while the label is shortened, and drop the long tooltips of the table menu and the round box.
- Shorten messages and descriptions that listed conditions, defaults and consequences beyond what the controls show, such as the table placement message and the end-match confirmation.
- Keep the replays closed while the player is seated in a match in progress, and drop the replay button from the table menu.
- Show the hand on the result page with the tiles' body below their faces, in the middle of a taller result frame.
- Let the host change the variant while computer players are seated. Computer players stay as the new variant's built-in computer player, and maid companions leave their seats unless the new variant accepts them.

### Removed

- Remove the candidate analysis shown for the viewer's decisions in Riichi mahjong replays; replays only play back what happened.

### Fixed

- Improve supporting text contrast on hovered interface rows.
- Open computer player choices beside the seat's button without leaving the lobby.
- Turn the computer player button's triangle upward while its menu is open, and make hovered lobby links stand out from the felt.
- Keep the scoring-card drawer button clear of an expanded settlement at ordinary tables, where a full payments page covered it.
- Keep the replay browser usable when an index entry is unreadable by skipping the affected entry.
- Count the point sticks and scoring cards already in the stick drawers when checking whether the mahjong boxes can supply a new match, as the drawers are only topped up to the starting kit.
- Show maid companions by their translated names in the room roster, the seat cards and replays, instead of raw translation keys.
- Keep tile engravings in their drawn proportions on every tile size, both in the interface and on the table, instead of stretching them to the shape of the tile.
- Stop tooltips from flickering while a table screen refreshes.
- Keep the replay's player names clear of the control bar and the export button.
- Keep the replay controls on screen in small windows by giving the wall and hand controls a row of their own when one row does not fit.
- Give result page tabs enough room for their full labels when space permits, both at the table and in replays.
- Draw riichi and honba sticks in their real proportions with their counts beside them, instead of squeezing them into small blocks.
- Keep quick toggles visible throughout active hands in every variant, and keep announcements, status messages, and turn controls clear of the seated player cards.
- Fix invitations in MCR, Sichuan mahjong, and Taiwanese mahjong rooms. Show player names in the scoring-card drawer at Sichuan mahjong and Taiwanese mahjong tables and return players to the table when they close it during play.
- Center action-button captions and tile previews on the button face in the immersive view at MCR, Sichuan mahjong, and Taiwanese mahjong tables, so they clear the lower edge.
- Keep the lobby's rule list at its scroll position and on the same page after changing the variant.
- Show the personal presets' kinds in a side rail so they read as the level above the server and local sources.

## [0.10.0] - 2026-10-17

### Changed

- Show fu, payment multiples, limit hands, uma, kong payments, dye values, stick and card kits and similar fixed values in the Mahjong Manual as tables on a new `mchjong:table` page, include the table text in the in-game rule explanations, and rewrite colon and semicolon lists in all four languages as sentences.
- Enable MCR on ordinary mahjong tables with manual wall handling, flower replacements, craftable scoring cards and debt cards, and physical drawer settlement; Sichuan mahjong and Taiwanese mahjong still require automatic tables.
- Enable Taiwanese mahjong and Sichuan mahjong on ordinary mahjong tables, so every variant can use either kind of table: manual wall handling, three dice for Taiwanese mahjong, Taiwanese flower replacements, the Sichuan dealer's jump tiles, manual draws and scoring-card settlement. Computer opponents now draw their winds at every ordinary table, and preset mahjong boxes hold three dice.
- Show the automatic mahjong table upgrade, point-stick marking, Red Five and dye recipes as one-example diagrams in the Mahjong Manual, remove recipe text that repeats the recipe diagrams, and describe in-world actions as left-clicks and right-clicks.
- Correct Mahjong Manual award entries against the scoring engine in all four languages: missing and unclear exclusions for MCR fan, Taiwanese tai applicability and robbed-kong wins, Riichi tanyao and suukantsu conditions, and unclear English wording.
- List the available bot choices for a seat in a selection screen instead of cycling them with repeated clicks; a seat with one possible change still applies it directly.
- Give Taiwanese mahjong the automatic win, no calls and automatic discard match controls and the tile sound effects that MCR and Sichuan mahjong already have.
- Merge the MCR, Sichuan mahjong and Taiwanese mahjong action and next-hand packets into shared table packets and use one view size limit; servers and clients must run the same version.
- Share Chinese-variant turn timers, prefer discarding the drawn tile on timeout, and charge human players only outside pauses and exit votes; separate Riichi persistence and recipient projection from game progression.
- Name the match-ending control End Match, distinguish its confirmation from Close Room, and correct compact labels and English label capitalization in the interface, keeping short English variant names in lists where nothing else could be meant.
- Reorganize the four rule chapters of the Mahjong Manual into one entry per concept in all four languages: define terms before relying on them, state each base rule before the preset differences, explain each Sichuan mahjong preset difference where its rule appears, name the MCR scoring edition, add the Riichi mahjong kuitan and swap-calling rules, and use the paper icon for the rule chapters.
- Watch live matches by walking around the table instead of opening a spectator screen; retire the spectator-access setting, retain spectator hand privacy, and extend in-world round, dealer, score and remaining-tile displays.
- Optimize Mahjong table, stool, tablecloth, and tile textures to match authentic Minecraft wood, metal, felt, and mineral relief styles, replacing procedural artwork generation with static texture resources.
- Redraw the mahjong printing plate, unfinished mahjong box and scoring cards with vanilla-style metal, dark oak and printed paper textures, replacing procedural artwork generation with static texture resources, and give the mahjong box model its own dark-oak case texture with a Green Dragon tile from the Kansai face preset set into the lid.
- Repair the Mahjong Manual's furniture recipe tables and use a cyan table cloth and a white mahjong stool in the recipe examples.
- Redraw Mahjong dyes with vanilla-style powder mounds, splicing crafting ingredient pigments for Mahjong Dye and scaling down Red Dora Dye and Undo Dye, replacing procedural artwork generation with static texture resources.
- Redraw the Mahjong Manual item texture with an isometric jade-and-brass book matching the vanilla Minecraft book perspective, replacing procedural artwork generation with a static texture resource.
- Rewrite the Mahjong Manual in all four languages around six chapters: tables and equipment, seating and play, and one chapter each for Riichi mahjong, MCR, Sichuan mahjong and Taiwanese mahjong. Give every yaku, scoring pattern and tai pattern its own text page, keep tile diagrams only for hand shapes that text cannot show, and point rule-setting explanations to the section describing each option.
- Restore the revised Patchouli handbook on `main`, with optional Fabric and NeoForge integration and standalone rule explanations when Patchouli is absent.
- Limit convenience hints to Riichi mahjong and remove the MCR, Sichuan mahjong and Taiwanese mahjong hint interfaces and calculations. Riichi hints show current waits and remaining copies only while tenpai.
- Center action announcements in muted text clear of the HUD, controls and private hand, keep current-discard cards on the right, and show immersive seat winds and status on player plaques. Use direct hand clicks for discards in all four variants and both views, retaining single-click and double-click settings and removing discard confirmation buttons.
- Unify room rule entry points and draft submission, organize Riichi rules into six persistent categories, move player count and preset selection into the draft, group hand display settings, centralize preparation member controls, and align Sichuan mahjong, Taiwanese mahjong and MCR navigation with four-language controls and explanations.
- Synchronize custom award selection, Mahjong Soul ancient yaku and checked-in client resources across all three Minecraft profiles, with Taiwanese mahjong library 0.2.0 and each profile's native loader adapters.
- Centralize tile-face images, runtime definitions and attribution in `presets/tile_faces`, then package them directly.
- Store formatted client resources in the repository for direct browsing, reuse the existing independent tile-face images, split point sticks and HUD icons into individual textures, package them in all loaders and verify generated files against their source generators.
- Allow individual default and custom award selection across Riichi and Taiwanese mahjong sets, and bundle all 14 Mahjong Soul ancient yaku with a four-player preset toggle, frozen replay rules and contained-award exclusions.
- Redesign lobby and settings hierarchy with a scrollable rule sidebar that accommodates additional variants, clearer primary actions and mouse-first controls; preserve the original felt-and-brass palette and accent scope, remove table and replay shortcuts and redundant checks, retain immersive table geometry and custom cloth, and render handbook examples directly from tile atlases with readable facing pages and inset margins.
- Update the embedded mcr-mahjong library to 0.1.1 across all three Minecraft profiles.
- Fit settings and lobby panels to their contents and reclaim empty preset navigation space.
- Align immersive wind-panel labels with the table plane and keep round labels within their displays.
- Correct English quantity forms and Traditional Chinese variable spacing.
- Balance MCR and Sichuan mahjong Bot attacks against per-opponent public danger and native payments; let attainable Taiwanese mahjong scoring routes outweigh limited efficiency differences while preserving live readiness and late-wall speed.
- Link settlement awards and rule settings to brief localized explanations and existing hand examples, with precise optional handbook navigation and keyboard return controls.
- Explain server-checked preparation shortages for the selected rules and briefly mark each human's assigned stool without changing seating controls.
- Replace all four Mahjong Manual award indexes' text tile examples with facing-page images, using the Kansai face preset for Riichi, the Hong Kong face preset for MCR, and the Sichuan and Taiwan face presets for their matching variants. Fit each example on one line and preserve winning tiles, public tiles and group boundaries in all four languages.
- Calibrate Riichi and Taiwanese mahjong tiles to the shared 33 × 24 × 17.5 mm envelope while preserving large MCR and Sichuan mahjong tiles; tighten tilted walls by their actual lengths, combine flowers and melds in a wrapping left public area, and align physical spacing, picking and display proportions.
- Publish the standalone Taiwanese mahjong library as `top.skyeyefast:taiwan-mahjong:0.1.0` on Maven Central with JVM 17 ABI validation, Dokka/sources artifacts, Apache-2.0 metadata and Java/Kotlin consumer verification; use its formal dependency on all three Minecraft profiles with shadow relocation and remove the source submodule and composite build.
- Synchronize complete Taiwanese mahjong play, persistence, 136/144 stock, packets, fixed-slot rendering, one built-in Bot, Replay, hints and localization into 1.20.1 and 26.1.2, retaining their loader/Java profiles and focused build/client validation.
- Offer one formal Taiwanese mahjong built-in Bot option, matching MCR and Sichuan mahjong; remove ineffective difficulty choices and reject unsupported Taiwanese mahjong Bot values in private saves.

### Added

- Add room-member equipment permissions, host removal with room-local rejoin restrictions, administrator table close and lobby kick commands, and a 15-minute timeout for matches paused without seated human players.
- Add the default-off Advance Idle Manual Actions room option for ordinary Riichi mahjong tables, allowing the host to advance idle players' manual steps when their clocks expire.
- Add server-data-pack Riichi and Taiwanese mahjong award sets with bounded conditions, host draft selection, server-owned definitions, four-language receipts and frozen native replay rules; evaluate custom han/yakuman/tai before selecting the winning interpretation and retain actual awarded values throughout scoring and presentation. Use Taiwanese mahjong library 0.2.0 candidate scoring, preserving separate flower payouts.
- Expand the four-language Mahjong Manual with independent Riichi, MCR, Sichuan mahjong and Taiwanese mahjong rule entrances, complete award indexes, tile illustrations, payment examples and preset differences. Align player rules, correct mixed-kong result labels and verify catalog coverage, links and in-game pagination.
- Add independent native Taiwanese mahjong replay recording and strict engine playback, resumable decision/automatic-flower/kong timelines, complete four-wind archives with exact long standings and participant permissions, and shared browser/viewpoint/settlement presentation; verify recorder restores, altered-record rejection and real Fabric replay navigation.
- Add recipient-safe Taiwanese mahjong built-in Bots with rule-driven discard/wait scoring, conservative call/kong decisions, shared room add/remove and fill controls, delayed paused/restored actions, inactive Bot clocks and automatic hand confirmations; verify complete one-human/three-Bot four-wind matches for both presets.
- Register Taiwanese mahjong as the fourth built-in variant with shared room/NBT lifecycle, recipient-safe Minecraft packets, independent 136/144 physical stock and fixed-slot scene, preset/payment/clock editors, playable seated/immersive actions, private settlement and complete four-wind matches. Add focused Fabric end-to-end coverage.
- Add fixed Taiwanese mahjong wall slots, strict private persistence and recipient-safe projections, plus an independent four-human engine session with four-wind matches, repeat-dealer progression, cumulative scores, clocks and resumable hand acknowledgements.
- Add the independent JVM 17 `taiwan-mahjong` hand library, five-meld analysis, source-qualified tai profiles and the `TaiwanHandAnalyzer` boundary. Audit all scoring patterns and provide an independent Taiwanese mahjong hand with physical wall/dealing, flower replacement, legal calls, passing, kong robbery and balanced settlement. Document the selected match-rule sources and unresolved interpretations; generalize the shared 144-tile stock factory.

### Fixed

- Keep MCR, Sichuan mahjong and Taiwanese mahjong rivers on a fixed six-column grid that starts at the left edge of the center indicator. Wall rails leave the first three river rows free, and later rows push the remaining wall stacks back toward their owners instead of moving discards elsewhere.
- Show the player information tooltip over a table seat as separate lines instead of one line with line-feed placeholder glyphs.
- Use Chow and Pung for Taiwanese mahjong actions in English, name the Sichuan mahjong table and replay entries after the game instead of SBR, write the blood-battle preset name in Chinese and Japanese without the English abbreviation, write the MCR settlement title with the full game name in Chinese, and use Title Case for English table and settlement titles.
- Keep room member control captions complete, stop offering removal for disconnected members, and use the same Close Room caption in both close-room confirmations.
- Ask for confirmation before an exit request that immediately closes the room, and explain the exit outcomes in the Exit button tooltip.
- Clarify scoring-pattern requirements in all four handbook languages, consolidate Riichi mahjong honor-tile yaku into one Yakuhai explanation, and link the open Tanyao setting to its rule-choice page.
- Craft stools from every wood family with any of the 16 matching carpet colors. Stools and cloths support all 16 dye colors while preserving their other components.
- Separate draw-time and call-time temporary furiten clearance, and prevent North replacements from qualifying the following discard for Kanburi.
- Correct four-language mahjong terminology and scoring explanations. Distinguish revealed hands from melds and concealed kans, retain natural Chinese payment wording, and fit Japanese minimum-han choices at the smallest window size.
- Align the Creeper tile-back mark with the vanilla face's uniform pixel grid.
- Draw Bot portraits on integer pixel boundaries so both eyes stay the same size at small UI scales.
- Merge equivalent Taiwanese mahjong ready-discard choices while retaining distinct tile faces and every physical ordinary discard.
- Offer one north-extraction action at a time when a three-player Riichi hand contains multiple norths, preserving replacement draws and drawn-north restrictions after Riichi.
- Fix Fabric and NeoForge IDE imports requiring an ungenerated Ponder source folder and duplicate Fabric gameplay fixture types; package generated resources from their task and compile shared fixtures once for tests and client smokes.
- Remove unused Java imports and members across gameplay, tests and client smokes. Dispatch automation smoke clicks through native screen input.
- Restore 26.1.2 immersive tabletop rendering within the native GUI clip range and normalize 1.20.1 tile normals after axis scaling.

## [0.9.1] - 2026-10-03

### Fixed

- Keep MCR and Sichuan mahjong immersive hands vertically stable as automation controls change, anchor shortened hands away from left-side melds, separate active clocks from action buttons, and use compact wind/void-suit and score labels in player cards.

## [0.9.0] - 2026-10-03

### Changed

- Share the complete Riichi table, player cards, action layout, camera, settings, settlement and replay presentation with MCR and Sichuan mahjong, preserving native flowers, winds, void suits, fan and payment records. Add their deal/draw/discard motion and native wind/void-suit center instruments, remove the settlement score background, and allow players and spectators to enter immersive view throughout preparation.
- Include synchronized world policy in MCR and Sichuan mahjong room snapshots.
- Unify Riichi, MCR and Sichuan mahjong lobbies with a separate variant sidebar, shared roster and preparation footer; use compact floating lobby/settings panels without left-edge control decorations or repeated headings, align rule editors and match toolbars, share World/Room/Personal settings, and use explicit personal choices with category-only resets.
- Unify table presentation with aligned square controls and HUD cards, stable furniture UVs and head/item transforms, original Mahjong effects and a distinct points beat before Riichi grade announcements.
- Give the Sichuan mahjong Bot gradual, public-copy-aware seven-pairs, all-pungs, full-flush and root/kong route evaluation for discards and calls, valuing compatible combinations through the shared scorer and current fan cap.
- Give the MCR Bot gradual, public-copy-aware eight-fan route evaluation for discards and calls, prioritizing viable scoring structures alongside tile efficiency.
- Run ledger-scored eight-hand Sichuan mahjong matches with dealer succession, explicit draw checks and persistent session hand advancement.
- Redraw the Kanto, Sichuan, Taiwan and Fujian face presets, remove their retired external source notices, and supply the regional presets as individual transparent PNG engravings for the shared atlas generator.
- Share the immersive canvas and seated camera controls between Riichi and MCR, with separate rule-specific scenes and explicitly named Riichi presentation components.
- Share exit voting and paused-match leave confirmation between Riichi and MCR, with explicitly named rule-specific network protocols and Riichi state.
- Keep Riichi lobby settings outside match views, name rule-specific state explicitly, and give MCR independent player persistence.
- Separate Riichi room and match ownership into `RiichiSession` and `RiichiGame`, with explicit restore state and Riichi-only view fields.
- Use one room view and action protocol for Riichi and MCR, with target-variant capacity and explicit MCR hand confirmation.
- Give Riichi and MCR one shared room lifecycle and one private table session save, with rule-specific match state and explicit Riichi naming.

### Fixed

- Avoid redundant MCR Bot route searches for pass-only replies and equivalent physical discards, and reject already out-of-range route candidates before allocating fits. Bound Snapshot CI workers and retain test reports and build diagnostics on failure.
- Use static hand labels in MCR and Sichuan mahjong replay selection and current frame wall counts, fit localized Sichuan mahjong void-suit badges while retaining full hover/narration names, and keep Riichi settlement operation hints readable at minimum window size.
- Restore full-size Chinese tiles for MCR and Sichuan mahjong, calibrate their independent 12-degree automatic-table lift rails to real table proportions, return melds to the owner’s left and place later river rows in actually vacated wall space; verify conserved post-deal, midgame and late-game positions across both Sichuan mahjong wall assignments without dynamic tile scaling.
- Render the automatic table’s center indicator housing and inactive seat panels before a match begins.
- Restore the Immersive view caption, separate lobby portraits from status text, use locale-appropriate phrasing and punctuation, reduce the stool inventory icon, and render furniture in both maid head slots with its full item textures and components.
- Separate MIL SBR 2025 from T/TFMJ 01—2024: use each preset's wall layout, refund the SBR shooting kong instead of transferring its income, distinguish Kong and Root fan names, and preserve secret bound first-discard choices through play, saves and replays.
- Keep Riichi extracted norths in the same horizontal rail as hands and melds.
- Omit walls from the immersive MCR table.
- Reveal MCR concealed kongs after a hand ends while keeping other concealed hands private.
- Highlight every tile in a wall pickup packet and allow grabbing any tile in that packet.

### Added

- Share private auto win, no calls and physical drawn-tile discard controls across Riichi, MCR and Sichuan mahjong, with rule-owned legal-action selection, MCR eight-fan qualification, Sichuan mahjong win/void/first-discard protection and restored per-seat preferences.
- Extend the shared, world-policy-controlled room convenience hints to MCR and Sichuan mahjong: private-hand discard progress, public unseen copies, scorer-backed MCR eight-fan qualification, Sichuan mahjong void tiles and capped ready values, and recipient-only passed-win restrictions through the common hand-hint interaction.
- Add one deterministic built-in Sichuan mahjong Bot for SBR 2025 and T/TFMJ 01—2024, supporting one human and three Bots through eight hands with shared room controls, private-view decisions, inactive Bot clocks, automatic confirmations, save restoration and replay participant flags.
- Configure Sichuan mahjong room rules before play through a grouped, server-confirmed editor, with exact preset/Custom labels, host-only stale-safe proposals and readiness reset.
- Record native Sichuan mahjong replays with physical openings, accepted decisions, complete settlement ledgers and cumulative scores, retain sealed hands through restart-safe matches, and browse event-by-event playback and final standings through the shared archive.
- Add seated and immersive Sichuan mahjong tables, recipient-safe hand and void-suit displays, shared exit voting, detailed ledger results and explicit next-hand confirmations through the eight-hand match.
- Add an independent Sichuan mahjong SBR 2025 hand engine, explicit rules, blood-battle payments and draw checks, private save/restore, and a shared three-variant lobby with Sichuan mahjong action controls.
- Add the Sichuan, Taiwan and Fujian face presets with regional flowers and framed white dragons. List the regional face presets in Sichuan, Hong Kong, Taiwan and Fujian order.
- Record native MCR replays with physical openings, authoritative decisions, penalties and settlement, and play them back on the MCR table through the shared archive.
- Add a built-in MCR Bot through shared room controls, supporting one human and three Bots through a complete sixteen-hand match with private-view decisions and persistent server scheduling.
- Add configurable MCR action clocks, safe timeout defaults, automatic draws and flower replacement, and timed hand confirmation with exact countdown restoration.
- Add seated and immersive MCR play with physical hand selection, shared camera controls and localized actions and fan names in all four languages.
- Add built-in Hong Kong tile-face preset with multicolored traditional flower engravings and white dragon frame.
- Play a fixed four-player, sixteen-hand MCR match on automatic tables using a complete 144-tile case, recipient-safe controls and separate fan settlement.
- Add discoverable external Riichi Bot choices with preset matching, server configuration and visible service errors.
- Add independent MCR physical scenes with offset four-wall geometry, compact six-column rivers, source-marked flat melds and a separate public flower area.
- Keep MCR walls in physical slots with two-roll opening metadata, first/third-stack dealer jumps and upper-before-lower front and tail traversal.
- Separate MCR declarations from Riichi actions and name shared meld structures independently of rules, with explicit library and presentation mappings.
- Select complete, appearance-matched 144-tile MCR stock from individual physical cases and map independent flower identities to item faces.
- Bind MCR matches to authenticated participants and observed seats, with presence pauses, unanimous hand advancement and restore-safe request identities.
- Add recipient-safe MCR views with private actions, concealed-kong redaction, public flower/penalty data and separate bounded view encoding.
- Add explicit MCR saves with validated wall/player state, resumable response windows and independent penalty/result restoration.
- Add raw MCR dealing and independent zero-sum win, wrong-win penalty and exhaustive-draw payment records.
- Add an engine-only sixteen-hand MCR match with ordered initial flower replacement, validated actions, single-winner arbitration, kong/robbing transactions and separate wrong-win penalties with hand-scoped stop-win status.
- Add the engine's standard 144-tile MCR stock, separate physical flower area and finite wall with automatic tail replacement and complete tile accounting.
- Add a privately bundled MCR hand-analysis boundary with explicit tile, meld and winning-context conversion and separate fan results; name the existing Riichi adapter `RiichiHandAnalyzer`.

## [0.8.2] - 2026-09-28

### Changed

- Show built-in preset identity as a gray tooltip annotation while keeping choice labels to preset names.
- Clarify personal settings and preset navigation with distinct category and source levels, and compact settlement tables with aligned numeric headings.
- Separate participant hand visibility, spectator information policy and physical open-hands presentation, with server-side redaction for each viewer role.
- Expand administrator World settings for spectating, invitations, convenience hints, experience rewards, replays, bots, companion players and room-rule restrictions; move Minecraft experience rewards out of mahjong rule options.
- Open personal settings and presets from the mod-list configuration button on Fabric/Quilt, Forge and NeoForge.
- Make tenpai hints a host controlled room option shared by all participants.
- Show parent scopes and inset preset choices in secondary menus.
- Move Touhou Little Maid integration out of the invitation entry into a dedicated handbook chapter, and rewrite handbook, rule, and interface texts across all four languages in native style.

### Fixed

- Show missing table supplies in the lobby before seat confirmation.
- Preserve hand order when automatic sorting is turned off and support drag reordering with an upward discard threshold.
- Keep immersive view active when an exit vote opens.
- Disable invitations for friends who are already seated in the room.
- Allow a nearby owner's maid to take an empty lobby seat before the owner sits down.
- Wait for the complete printing batch before a Create press moves blank tiles into a mahjong box.
- Advance each settlement stage early only after every human player confirms, and show its remaining seconds in the single top action.

## [0.8.1] - 2026-09-27

### Changed

- Keep computer-player selection on the built-in Easy and Hard opponents.
- Reuse evaluated search leaves when comparing computer-player continuations.
- Recognize resolved post-riichi discards as opponent-specific safe tiles and price incomplete closed-hand riichi scenarios consistently.
- Expand HARD's one-shanten search to compare non-advancing shape improvements, and weigh push/fold commitments by public opponent pressure and visible tile stock.
- Evaluate riichi value with conditional unseen ura indicators and a consistent deposit cost, while reserving bounded search capacity for replacement declarations.
- Hot-reload local and server preset ZIPs, separate preset sources with name/ID tooltips, and share each player's server voice for declarations and winning-hand recordings.
- Align table sound subtitles with vanilla accessibility subtitle conventions across supported languages.

### Fixed

- Compare searched bot actions at a common decision horizon and retain distinct candidate routes within the search budget.
- Provide Kotlin's enum API on loader IDE classpaths and remove unused Java imports.
- Avoid transient Java nullness warnings during IDE project import.
- Remove unused Java declarations and a constant-only smoke assertion, and align IDE suppression diagnostics with compiler requirements.
- Account for four-meld pair waits and guaranteed toitoi value, and preserve safer final-discard tenpai or nagashi settlements in computer-player decisions.
- Anchor compact immersive player plaques to their seat edges for clearer orientation.
- Bring immersive rivers closer to the center and keep player plaques clear of hands and melds.
- Keep opaque dyed tile backs intact on immersive side hands.
- Draw one Mojang banner mark on tile backs.
- Render Mahjong furniture and supplies in the player's head slot.
- Preserve complete maid model translation keys when playing on a server.

## [0.8.0] - 2026-09-26

### Added

- Automatic-table packet dealing animations in immersive view, preserving the selected view between hands.
- Optional craftable Patchouli handbook in four languages, with a starter copy for each player, equipment recipes, playing guidance and an installation recommendation in chat.
- Invite controls beside vacant seats in the lobby, opening the online player selector.
- Pale oak tables, stools and tile material with matching crafting and stonecutting recipes for Minecraft 26.1.2.
- Zip preset archives for custom tile faces, tile backs, riichi sticks and voice packages, synchronized from the server to connected clients.
- Mahjong box tile-back selector screen allowing players to inspect and choose from available tile-back presets.
- Personal preset configuration screen for selecting custom riichi stick models and localized voice announcements.
- Built-in banner tile-back preset and vanilla item riichi stick presets.
- Sequential voice playback and score announcements during settlement, with synchronized yaku highlights.
- Dedicated voice and sound event distinguishing double riichi declarations.
- Configurable match rule awarding player experience points according to final uma standings.
- Create workshop recipe animations across recipe viewers, including REI recipe support on NeoForge.
- Gradual, copy-aware yaku route evaluation for training opponents.

### Changed

- Align Patchouli handbook, Ponder tutorials, rules and controls copy across all four languages with official Minecraft phrasing and natural game terminology.
- Lower first-person supply grips to keep tile faces clear and restore native arms in the 26.1.2 special-item renderer.
- Use a single Kan label for open, concealed and added kan actions and hints in all four languages.
- Bound routine verification to affected behavior, consolidate client smoke scenarios, and make screenshot capture explicitly selectable; keep maintenance guides focused on current contracts.
- Synchronize corner meld placement and hand clearance to both compatibility profiles, plus Ponder overlay placement to 1.20.1, and advance the release branch pins.
- Synchronize post-0.7.2 changes across the Minecraft 1.20.1, 1.21.1 and 26.1.2 loader profiles, with signed branch ancestry and reviewed release pins.
- Face and back presets use paginated box screens, with four sample tiles for each face design and one Mahjong dye consumed per successful change.
- Client and server mod settings are stored in TOML format (`mchjong.toml` and `mchjong-client.toml`).
- Create workshop Kansai face printing uses a single face plate.
- Training route matching uses packed copy-capacity caches, reusable group masks, sparse target checks, direct pair/companion evaluation and conservative head bounds. Cached continuation ordering retains deterministic ties, and exact one-shanten advances use every tied best-shanten discard from the library.
- Hard opponents evaluate every effective draw and tenpai continuation from one-shanten candidates. Calls compare route value and closed-hand opportunity with their actual progress. Decision-local caches, reusable route tables and scratch buffers, and conservative distant-branch score bounds reduce repeated evaluation work.

### Fixed

- Resolve build dependencies, plugins and Minecraft downloads through official repositories.
- Preserve client-side maid seating when vehicle following is disabled, including restored companions and assigned seat changes.
- Align the box face and back selectors, show both only with Mahjong dye, and apply their selections together from the main screen for one dye.
- Training opponents reserve search for passing when comparing calls, evaluate replacement alternatives at matching depth, and retain the closed-hand riichi option at both difficulty levels.
- Use supported loader APIs for native model rendering, resource identifiers and client registration across Minecraft profiles.
- Keep Ponder item controls above the table and tutorial text in the standard reading area so the furniture remains visible.
- Anchor immersive melds at every player's right-hand cloth corner, with complete tile bounds inside the cloth and matching animation positions. Increase crowded hand-to-meld clearance in both immersive and seated views.
- Keep the authorized Mahjong box menu open while choosing face and back presets, and retain its native close lifecycle.
- Tile faces keep an opaque white plate with a rear surface visible through glass, including hidden hands and face-down walls. Glass shells render after opaque plates. Only visible identities show printed artwork, and standing faces retain their owner-facing orientation in both views. Immersive melds stay in one row at their original depth while standing hands move aside.
- Voice event regression coverage checks both the declaring player and another seated player. Box smoke checks use the preset button's translation key, and visibility smoke accepts the room's initial mode.
- The built-in Mojang back pattern matches the vanilla banner emblem.
- Settlement receipts keep han badges next to yaku names and enlarge points and hand grades.
- Personal voice presets play for the selecting player's declarations and wins instead of other players' actions.
- Stool vehicles persist through logout and chunk saves, preserving seated players and maid companions.
- Tile faces fall back to default Kansai artwork when a requested custom preset archive is unavailable.
- Concealed kans preserve eligible iipeikou routes, with focused regression coverage alongside copy-aware caches and complete tenpai-discard enumeration.
- HUD deposit counters and score displays retain standard riichi stick icons regardless of personal stick presets.
- Red five composition automatically adjusts to the available tile stock when initializing table rules.
- Rule navigation page order and hand visibility option ordering match the settings screen layout.
- Immersive focus indicator size is enlarged for clearer tile targeting.
- Immersive table cloth boundaries and meld placement align accurately with physical tile positions.
- Built-in banner tile-back artwork renders with clean single-color marks.
- Training opponents advance the narrated settlement stage, and retain valuable dama continuations when comparing riichi.

## [0.7.2] - 2026-09-25

### Added

- Creative inventory lists mahjong stools in all sixteen dye colors, with localized names.

### Fixed

- Companion portraits and stool seating display and behave correctly.
- Replacement tiles draw from their physical dead-wall slots.
- Immersive melds follow table order, and flat tile layers align with physical tiles.
- Settlement controls separate the skip action from hand hints, with final standings appearing at the settlement midpoint.
- Automatic play settings reset at the start of each hand.

## [0.7.1] - 2026-09-24

### Added

- REI displays MChjong supply recipes with ingredient choices and shaped or shapeless layouts.
- Modrinth and CurseForge publication for all seven supported loader artifacts.

### Compatibility

- REI supply recipes are available on Minecraft 1.21.1 Fabric and NeoForge, 1.20.1 Fabric and Forge, and 26.1.2 Fabric and NeoForge.
- Fabric and Quilt releases require Fabric API.
- Loader-specific validation coverage is recorded in [Compatibility and verification](https://github.com/SkyEye-FAST/mchjong/blob/97f2da91d5d04cd5d38887b6f83f77f4cfd6b553/docs/COMPATIBILITY.md).

## [0.7.0] - 2026-09-24

### Added

- Mahjong tile blanks can be cut from all eleven wood plank types, each retaining its own wood color.
- Mahjong boxes accept Undo Dye in the dye compartment to clear tile-back dyeing through the Remove dye action.
- Optional Create workshop with efficient sawing and mixing, reusable face-printing plates, two-target back dyeing, single-tile red-five application and automatic packing.
- Component-aware JEI/EMI workshop examples and localized Ponder production and dyeing tutorials.
- Optional Touhou Little Maid and Orihime integration with dedicated mahjong tasks and table seating.
- Rule option descriptions in rule screens and tooltips across all four supported languages.

### Changed

- Tile inventory models show their thickness in 3D, and blank fronts use the same material finish as undyed backs.
- Mahjong dye requires white dye alongside black, red, green and blue. Mahjong boxes use a shaped chest, wooden-slab, leather and iron-nugget recipe.
- Simplified Chinese translations standardize mahjong terminology for rule presets, extensions, bot actions and table furniture ([#5]).

### Fixed

- Settlement screens preserve table tile-back dye and material choices on concealed kongs.
- Symmetric rasterization removes asymmetric pip boundary protrusion on dice textures.
- Orient tile-back textures on face-down walls upright toward the table center ([#3]).
- Winning ron declarations resolve immediately ahead of lower-priority chi, pon or kan prompts ([#4]).
- Inactive or abandoned matches pause turn timers and confirm final departure before vacating seats.
- Dice roll controls appear after all four walls are built on manual tables.
- Unavailable rule presets remain visible with explanatory requirements.

### Compatibility

- Minecraft 1.21.1: Fabric, Forge and NeoForge; Minecraft 1.20.1: Fabric and Forge; Minecraft 26.1.2: Fabric and NeoForge. Quilt uses the corresponding Fabric JAR.
- JEI is available on all seven builds. EMI covers Fabric and NeoForge on 1.21.1, and Fabric and Forge on 1.20.1. REI provides catalogue and recipe viewers on supported profiles.
- Ponder tutorials target Fabric and NeoForge on 1.21.1, and Fabric and Forge on 1.20.1.
- Create workshop integration targets NeoForge on 1.21.1, and Fabric and Forge on 1.20.1.
- Touhou Little Maid and Orihime integrations target Fabric and NeoForge on 1.21.1, Fabric and Forge on 1.20.1, and tested prerelease builds on 26.1.2.
- Minecraft 1.21.1 requires Java 21; Minecraft 1.20.1 requires Java 17; Minecraft 26.1.2 requires Java 25.
- Loader-specific validation coverage is recorded in [Compatibility and verification](https://github.com/SkyEye-FAST/mchjong/blob/97f2da91d5d04cd5d38887b6f83f77f4cfd6b553/docs/COMPATIBILITY.md).

## [0.6.0] - 2026-09-22

### Added

- Shift-wheel height adjustment for the seated camera.
- Resource packs can add and override tile-face presets, with namespaced identities retained on printed tiles and synchronized tables.
- Transparent pattern layers for tile backs and table cloths, shared by world, item and immersive rendering.
- Resource-pack JSON models and textures for riichi deposits.
- Minecraft 1.21.1 Forge support, including the shared JEI recipe integration.
- Minecraft 1.20.1 Fabric and Forge builds with native item NBT, networking, rendering, and JEI, EMI, REI and Ponder integrations.

### Changed

- Slightly lower default seated camera height for a closer table-level view.
- Riichi stick icons and physical deposits share a blue, white-dot design matching the 1,000-point stick.

### Fixed

- Players retain their room membership while automatic seating moves them to their assigned wind.
- Forge development launches discover the mod and its resource pack together, and additional riichi-stick models load correctly.

### Compatibility

- Minecraft 1.21.1: Fabric, Forge and NeoForge artifacts; Minecraft 1.20.1: Fabric and Forge artifacts. Quilt uses the corresponding Fabric JAR.
- JEI is available on all five builds. EMI, REI and Ponder integrations target Fabric and NeoForge on 1.21.1, and Fabric and Forge on 1.20.1.
- Minecraft 1.21.1 requires Java 21; Minecraft 1.20.1 artifacts target Java 17.
- Loader-specific validation coverage is recorded in [Compatibility and verification](https://github.com/SkyEye-FAST/mchjong/blob/97f2da91d5d04cd5d38887b6f83f77f4cfd6b553/docs/COMPATIBILITY.md).

## [0.5.3] - 2026-09-22

### Added

- Room hand visibility choices: open hands, visible to all players, visible to riichi players, and visible only to self.
- Table-side spectators can see upright hand faces when the room permits all players to view them.

### Changed

- Lobby controls provide direct access to player count, rules, hand visibility, clocks, invitations and participants.
- Settlement screens advance after a 10-second countdown. Completed matches show final standings and return the group to the lobby, where players can leave or the host can dissolve the room.

### Fixed

- Concealed tile fronts form a complete beveled shell without gaps around the face covering.

## [0.5.2] - 2026-09-22

### Added

- Dedicated creative mode tab featuring a Hatsu tile icon, cataloging mahjong supplies and all sixteen colored table cloths.
- Localized names for all wood table variants and sixteen table cloth colors across English, Japanese, Simplified Chinese, and Traditional Chinese.

### Changed

- Default table cloth crafting recipe and standard table finish updated to cyan wool and carpet.
- Low-resolution tile materials, dice faces, and dyed table cloths enriched for sharper contrast and visual detail.
- Loader builds separated into dedicated Fabric and NeoForge subprojects under an aggregator root Gradle project.
- Verified download mirrors configured for Fabric Loom and NeoForm runtime manifests.

### Fixed

- Immersive turn clocks and action buttons repositioned to prevent overlapping player hands and maintain clear discard visibility.
- Immersive game controls scale consistently across GUI scales, and mahjong box interaction simplified for item insertion.
- Blank tile stonecutting recipes updated to reliably accept bone blocks and smooth stone.

## [0.5.1] - 2026-09-22

### Added

- Roughly Enough Items (REI) integration displaying table variants, blank tile materials, and point-stick crafting recipes.
- Point-stick drawer recipient cycling via mouse wheel or direct row selection, with Shift-click shortcut delivery directly into the selected recipient's row.

### Changed

- Stonecutting bone blocks yields 24 unmarked point sticks, and point-stick marking requires eight blank sticks and one dye per craft.
- Live immersive play keeps river discards at normal brightness and distinguishes tedashi from tsumogiri through motion arcs and trajectory timing, reserving dimmed discards for replay diagrams.

### Fixed

- Dismounting or standing from a stool in an unstarted game lobby immediately vacates the seat and transfers room hosting when applicable.
- Manual match preparation requires point sticks to be fully stocked in the mahjong box before starting.
- Red fives are preserved across tile face preset engravings and back recoloring.
- Immersive settlement and exhaustive draw score panels scale to the fixed 1280 × 800 canvas with aligned click targets and meld displays.
- Immersive hand tiles align to a uniform baseline with raised selection offsets.

## [0.5.0] - 2026-09-21

### Added

- Mahjong boxes accept any vanilla dye in their dye slot to recolor the stored tile backs to all sixteen Minecraft dye colors; undyed tiles use their material texture, while dyed glass uses translucent stained glass instead of an opaque back.

### Changed

- Immersive play now uses a fixed 1280 × 800 virtual canvas with a unified perspective table, solid tiles, upright opponent hands, foreground hand rack, perimeter player plaques and a compact point-stick display. Larger captions and a separate action rail keep the hand and rivers readable; sideways riichi discards align to the top of their row. GUI scale and window size apply one uniform letterboxed scale.

### Fixed

- Immersive wait previews enlarge the hint target, tile faces and text for the fixed canvas.
- Immersive toolbar buttons fit their full translated captions at the enlarged text size.
- Immersive keyboard help and footer clocks use the enlarged caption size.
- Added-kan tiles render from back to front so the rear tile's shadow keeps the called tile's face clear.

## [0.4.1] - 2026-09-20

### Added

- Compact stocked mahjong boxes in creative inventory and recipe viewers (JEI, REI, EMI) providing pre-sorted 144-tile sets with zero, three, or four red-five presets.

### Changed

- Engine legal actions and tile domain utilities migrated to Kotlin.

### Fixed

- Unstarted game lobbies are released when all seated players leave or log out before the match begins.

## [0.4.0] - 2026-09-20

### Added

- Physical 25,000-point point stick reserves in table side drawers, with interactive dealer dice rolling, dice-driven wall breaks, and manual drawer payments.
- Presence lifecycle separating room membership from physical stool seating, with automatic stool remounting when returning to matches and non-blocking table exit flow.
- Real-time private furiten indicators displayed on the local player card during seated play.
- Interactive wait previews displaying winning tiles, remaining unseen counts, and han valuations centered above the private hand.
- Hold-C seated camera zoom and right-drag table translation controls with configurable keybindings.
- Bounded tile development search and push/fold defensive evaluation for training bots aligned with shared engine rules.

### Changed

- Training bot opponents consolidated into Easy and Hard difficulty presets.
- Seated HUD uses compact player cards and integrates enlarged dora indicators into the central score panel header.
- Immersive play arranges table action and opponent hands around a shallow-perspective felt surface with public wall stacks, beveled tiles and a centralized round/score panel; tsumogiri is dimmed separately from tedashi.
- Seated inspect zoom is stronger, and manual-table drag source/drop hit areas are more forgiving while remaining bounded to the owning side.
- Immersive seat depth now scales the opposite and side players, river rows gain subtle perspective, the private hand has a shallow foreground arc, and player labels/automation controls occupy less of the table.
- Immersive draws and discards animate through screen-space table coordinates; tsumogiri uses a shorter path, tedashi a higher arc, and riichi rotates as the tile lands.
- Engine settlement calculation, hand analysis helpers, replay recorder, and Tenhou export subsystems migrated to Kotlin.

### Fixed

- Stool interactions ignore right-clicks while sneaking, preventing accidental sitting when placing blocks or handling items near tables ([#1]).
- Wall break opening orientation follows dealer position and dice throw direction.
- Pregame wind drawing lotteries generate uniform seat distributions with independent outcomes.
- Mod display name corrected from MCjhong to MChjong across manifests, documentation, and translations ([#2]).

## [0.3.2] - 2026-09-18

### Fixed

- Riichi discards align with river top edges across table-board and 3D views.

## [0.3.1] - 2026-09-18

### Added

- Immersive screen-space mahjong layout with a clickable private hand, public melds and rivers, usable under world obstructions with the existing selection and keyboard controls.
- Player skin portraits before names in table, room and result views, with distinct practice-bot portraits.
- Hold-C seated zoom, forward/back camera movement with right-drag, and administrator world-policy editing in Settings.

### Changed

- Room seat cards contain bot controls, with a centered primary preparation button and table-specific seating guidance.
- Immersive opponents and discards face inward around the player's bottom hand.
- Immersive view requires 480 × 300 logical GUI pixels to keep side rivers readable, with a localized size hint and automatic return to the seated view when resized smaller.

### Fixed

- Player invitations resolve online UUIDs and names correctly.

## [0.3.0] - 2026-09-18

### Added

- Default-off personal tenpai hints show structural waits and unseen-copy counts, with legal-discard previews and shared public-tile accounting for training bots.
- One/two/four-yaku-han minimum and East-only/East–South options for Mahjong Soul and Tenhou, with length-aware extensions, replay labels and an explicit custom bankruptcy control.
- Automatic north extraction in three-player matches, with server-validated legal declarations, win priority and normal robbery/replacement handling.
- World, room and personal settings, administrator-controlled hand visibility and optional safe invitation teleportation, plus transferable room ownership.
- Pregame wind drawing for ordinary tables and randomized seating for automatic tables, with server-verified mounts before readiness and a fresh assignment for each match.
- Per-seat bot selection and difficulty controls throughout room preparation, with wind reservations and host ownership preserved during repositioning.
- Bot tile-efficiency, visible-tile availability, open-yaku calling and public-information push/fold analysis, with bounded easy, normal and hard policies.
- Editable rules with named presets, independent scoring and progression options, physical red-set restrictions, starting/return/target points, and fixed or floating-player placement bonuses. Drafts use explicit apply/cancel and are validated by the server. Complete rules are retained in saves and native replays.
- Undo dye restores ordinary fives from red fives while preserving their other components.
- Tile-name and mpsz tooltip preferences, defaulting to localized names; flowers use 1q-8q, with four seasons followed by plum/orchid/bamboo/chrysanthemum in Kansai or fortune/prosperity/longevity/nobility in Kanto.
- Craftable mahjong dye, reusable creative mahjong dye, separate box compartments and atomic 136/144-tile face printing with built-in Kansai and Kanto designs.

### Changed

- Match automation controls remain directly interactive when compact or expanded, with localized short labels, full-name tooltips, visible state indicators and a separate collapse arrow.
- Overhead view fits the complete table between the HUD and private hand, adapting to viewport size with reduced perspective distortion.
- Localized room controls use natural opponent names, action captions are centered, and clocks and world-overlay prompts use text shadows for readability.
- Tile-face printing is performed inside the box with mahjong dye; stonecutting prepares raw blanks and recipe viewers describe the surviving crafting operations.
- Red dora dye and undo dye each yield four per craft; 136/144-tile box face printing produces and restores ordinary no-red sets.
- Boxes may hold spare tiles and supply the exact matching 136/108-tile subset required by the selected rules. Rule screens distinguish preset options, rule details and custom settings; unavailable red compositions show a shortage tooltip.
- Padded wooden stools have their tapered legs and carpet/slab/fence recipe restored while retaining the current seated and overhead cameras.

### Fixed

- Red dora options validate a complete matching set, including four ordinary fives per used suit for no-red play. The room home screen highlights a selected no-red configuration in red.
- Settlement score changes play once per result and retain their progress across page navigation and screen rebuilds.
- Ready bots retain their readiness while human players move to their assigned stools.
- Waiting-room status distinguishes empty places from absent participants and displays the current preparation step.
- Clockwise wall draws, counterclockwise player turns and stable upper/lower dead-wall layers across manual handling, rendering and animation.

## [0.2.0] - 2026-09-17

### Added

- Optional Ponder integration on Fabric and NeoForge, with three animated guides and four-language localization.
- Contributor guidance in `AGENTS.md`, including architecture, validation and signed delivery workflows.
- Survival crafting for ordinary and automatic tables, eleven wood families, removable sixteen-color cloth, boxes, tiles and point sticks.
- Server-authoritative manual shuffle, wall construction, starting-tile pickup and draws on ordinary tables. Automatic tables keep automatic handling.
- Physical 136-tile box validation, six tile materials, genuine translucent glass, batch engraving and whole-box dyeing.
- High-resolution 3D rendered mod icon artwork for loader mod lists.
- Component-preserving furniture drops, stonecut engraving, box storage and side-drawer point-stick storage with manual payments.

### Changed

- The seated first-person view uses standing eye height at the stool position, adapts FOV to window aspect ratio to frame the playing surface, and stays consistent when opening or closing the controls.
- Mahjong stools are low floor cushions with thin wooden bases, crafted in a 2 x 2 grid from carpets and matching wooden slabs.
- Ordinary tables use physical drag gestures to shuffle scattered tiles, build walls, take packets, draw and collect a completed hand.
- Tables retain their compact 3 x 3 footprint, with matching furniture, collisions, seats and camera range.
- Melds extend left from the player's right-hand table corner beside the hand. Hands stay centered where space permits and shift left only by the clearance required by actual melds and the drawn tile, without reserving unused slots. Extracted norths use two short rows on the left, clear of the adjacent corner.
- Furniture uses original pixel wood, fabric and metal textures with beveled frames, tapered legs, padded stools and detailed case hardware.
- All six tile materials have opaque white faces; material colors and glass transparency remain on the body.
- Wall columns and layers and normal river rows now touch edge-to-edge, including width-aware sideways riichi discards.
- Texture/model generation and recipe/tag/loot generation have independent outputs and tests.

## [0.1.0] - 2026-09-16

### Added

- Three- and four-player riichi mahjong gameplay on in-world tables for Fabric and NeoForge.
- Shared scoring and rules engine with configurable table rules and open-hand games.
- Animated wall setup, dealing, discards, calls, kans, riichi sticks, and settlement stages.
- Compact in-game table controls, settlement panels, configurable decision clocks, and unanimous table-exit voting.
- Player invitations, table sound effects and custom resource-pack recordings.
- Private replay archives with timeline playback and Tenhou JSON export.
- English, Japanese, Simplified Chinese, and Traditional Chinese localization.
- Deterministic high-resolution tile artwork generation and resource-pack tile-back customization.
- GitHub Release automation for tagged versions, publishing both Fabric and NeoForge artifacts.

[Unreleased]: https://github.com/SkyEye-FAST/mchjong/compare/0.15.2...HEAD
[0.15.2]: https://github.com/SkyEye-FAST/mchjong/compare/0.15.1...0.15.2
[0.15.1]: https://github.com/SkyEye-FAST/mchjong/compare/0.15.0...0.15.1
[0.15.0]: https://github.com/SkyEye-FAST/mchjong/compare/0.14.1...0.15.0
[0.14.1]: https://github.com/SkyEye-FAST/mchjong/compare/0.14.0...0.14.1
[0.14.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.14.0
[0.13.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.13.1
[0.13.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.13.0
[0.12.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.12.1
[0.12.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.12.0
[0.11.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.11.0
[0.10.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.10.0
[0.9.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.9.1
[0.9.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.9.0
[0.8.2]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.8.2
[0.8.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.8.1
[0.8.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.8.0
[0.7.2]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.7.2
[0.7.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.7.1
[0.7.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.7.0
[0.6.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.6.0
[0.5.3]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.5.3
[0.5.2]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.5.2
[0.5.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.5.1
[0.5.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.5.0
[0.4.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.4.1
[0.4.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.4.0
[0.3.2]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.3.2
[0.3.1]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.3.1
[0.3.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.3.0
[0.2.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.2.0
[0.1.0]: https://github.com/SkyEye-FAST/mchjong/releases/tag/0.1.0
[#1]: https://github.com/SkyEye-FAST/mchjong/issues/1
[#2]: https://github.com/SkyEye-FAST/mchjong/issues/2
[#3]: https://github.com/SkyEye-FAST/mchjong/issues/3
[#4]: https://github.com/SkyEye-FAST/mchjong/issues/4
[#5]: https://github.com/SkyEye-FAST/mchjong/issues/5
