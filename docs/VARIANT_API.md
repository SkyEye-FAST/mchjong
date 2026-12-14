# Variant API

Another mod can add a mahjong variant to MChjong. The new variant then appears in
the table lobby and keeps replays and statistics like the built-in variants. This
guide is for authors of such mods.

## Stability

The API is experimental. It consists of the declarations annotated with
`@VariantApi`; an annotated type includes its members. Every other public
declaration in MChjong is internal. The API follows MChjong's version, and any
minor release may change it. The [changelog](../CHANGELOG.md) notes each change.
Build against the MChjong version your mod declares as its dependency.

## Dependencies

A variant mod needs two artifacts at compile time:

- The engine, `top.skyeyefast:mchjong-engine:<MChjong version>` from Maven
  Central, for example `0.14.0`. Add it as a compile-only dependency and do not
  bundle it. MChjong's jar carries the same engine at runtime, so a second copy
  would conflict with it.
- MChjong's loader jar, from Modrinth's Maven repository `https://api.modrinth.com/maven`
  as `maven.modrinth:hJSGmT3A:<version ID>`. Every loader and Minecraft version of
  one release shares the same version number, so use the version ID of the file
  you need, shown on that file's Modrinth page. On Fabric, add it with
  `modCompileOnly` or `modImplementation`. On Forge for Minecraft 1.20.1, wrap it
  in `fg.deobf`.

Minecraft supplies Gson. The engine's Kotlin classes use a Kotlin runtime that is
relocated inside the engine jar, so call them as Java classes.

Declare a required dependency on the `mchjong` mod in your mod's metadata, on both
the client and the server.

## Parts of a variant

A variant has an engine half and a Minecraft half. Keep your classes in your own
packages, never under `top.skyeyefast.mchjong`.

The engine half is a `VariantDefinition`. It creates and restores the variant's
`TableSession`, declares the seat counts, payment medium and dice, and validates
and summarizes replays. Declare the variant's identity once with
`MahjongVariant.declare("NAME")`. The name must match `[A-Z][A-Z0-9_]*` and
contain at most 64 characters. It is stored in table saves, replays and
statistics, so never change it after a release. Start it with your mod ID,
for example `EXAMPLEMOD_RIVER`, so it cannot collide with another mod's variant.
The lowercase key derived from the name, such as `examplemod_river`, appears
in commands and language keys.

The session can override `signals()` to report the dealer, the seat that must
act, the tiles left in the live wall, the hand's winners and each seat's public
points (empty outside a match), all taken from its spectator view. The match
monitor turns them into redstone signals and exposes them to Create displays.
The default reports only whether a match is in progress or finished and how many
seats are occupied.

A session that deals automatically waits for the deal at the start of each
hand. It calls `beginDeal()` when a hand starts and returns early from `tick()`
while `tickDeal()` returns true, so computer players, automation and move clocks
wait and `signals()` reports no seat to act. Explicit legal actions are still
accepted. The table chooses the standard or quick duration with
`configureDeal(boolean)`; `dealTicks()` returns it, or `0` with manual handling,
and `TableRoomView` carries it to clients, which play the deal over the same
time.

A definition can offer its presets for Free Play by overriding
`freePlayProfiles()`. Each `FreePlayProfile` stands for one preset. It gives the
seats, dice, hand size, payment medium and starting balance, whether only the
end tiles of a concealed kong lie face down, and the complete tile sets the preset
accepts, each with the rules the mahjong calculator uses for it. Put the
preset's default tile set first; a Free Play lobby moves to a later set when the
table's boxes cannot supply the current one. The profile ID is the variant key, a
slash and the preset name in lowercase, such as `examplemod_river/standard`.
Free Play table saves store it, so never change it after a release.

The Minecraft half has two parts:

- a `TablePayloadVariants.Variant` that projects a session into the view each
  player may see and encodes the view and any rules proposal for the network;
  it can also override `roundCaption(TableSession)` to return the current hand's
  spectator-visible round label for match monitors and Create displays, or
  `null` when the variant offers none;
- on the client, a `ClientVariantDefinition` that opens the lobby, table, rules
  and results screens, renders the table in the world, and presents replays and
  statistics. A variant played like the Chinese variants can implement
  `ChineseClientDefinition` with `ChineseTableControls` and reuse MChjong's
  Chinese table, lobby and results screens.

To use the shared settlement sequence, have the session report the receipt
allowance and call the shared settlement tick before advancing gameplay. The
session supplies the next-hand action. In the client result state, supply the
dealer, the tie-ranking rules and the transfers between seats so the point
changes match the table. A variant that checks ready hands at an exhaustive draw
also supplies each seat's waits, so the hand page shows them; other variants
supply an empty list.

For a variant that supports companion players, make `allowsCompanionPlayers()`
respect the world policy and use `canAddCompanion(owner)` to check lobby and owner
eligibility before looking for a physical seat. `joinEntityBot()` also validates
the seat and companion identity.

The base session accepts manual timeout changes from the host of a manual
table in the lobby. Variants that offer this setting use `manualTimeout()` when
deciding which physical operations count toward the turn clock. Use
`changeTableMode()` when equipment changes the room mode and
`restoreManualTimeout()` after restoring the room from a save. A variant may
override `configureManualTimeout()` to decline the setting.

The server decides what each player may see and do. Remove from a projected view
anything its recipient may not know, such as other concealed hands and future wall
tiles, and validate every client action against the current decision before
applying it.

## Registration

MChjong finds variant modules through `java.util.ServiceLoader` on every loader:

1. Implement `top.skyeyefast.mchjong.variant.VariantModule`. Its `register()`
   calls `VariantDefinitions.register` with your definition and
   `TablePayloadVariants.register` with its payload variant.
2. Implement `top.skyeyefast.mchjong.client.ClientVariantModule`. Its
   `register()` calls `ClientVariantDefinitions.register` with your client
   definition.
3. List each class in a service file named after its interface:
   `META-INF/services/top.skyeyefast.mchjong.variant.VariantModule` and
   `META-INF/services/top.skyeyefast.mchjong.client.ClientVariantModule`.

MChjong calls the common modules when it loads, and the client modules when its
client part loads on a client. Your module's `register()` must only register: the
registries freeze at their first read, and a registration after that fails. For
the same reason, do not call the registries from your own mod's initializer, and
do not read them during initialization, for example through
`MahjongVariant.values()`. MChjong's own variants come first, followed by other
mods' variants in order of their fully qualified module class names.

### Minimal skeleton

Place your module classes outside `top.skyeyefast.mchjong`, declare the identity
once on the shared engine definition, and wire common and client registries
from separate `ServiceLoader` entry points:

```java
package com.example.river;

import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.network.TablePayloadVariants;
import top.skyeyefast.mchjong.variant.VariantModule;

public final class RiverVariantModule implements VariantModule {
    public static final MahjongVariant VARIANT = MahjongVariant.declare("EXAMPLEMOD_RIVER");

    @Override
    public void register() {
        VariantDefinitions.register(new RiverVariantDefinition());
        TablePayloadVariants.register(VARIANT, new RiverTablePayloads());
    }
}
```

```java
package com.example.river.client;

import top.skyeyefast.mchjong.client.ClientVariantDefinitions;
import top.skyeyefast.mchjong.client.ClientVariantModule;

public final class RiverClientModule implements ClientVariantModule {
    @Override
    public void register() {
        ClientVariantDefinitions.register(new RiverClientDefinition());
    }
}
```

Register `com.example.river.RiverVariantModule` in
`META-INF/services/top.skyeyefast.mchjong.variant.VariantModule` and
`com.example.river.client.RiverClientModule` in
`META-INF/services/top.skyeyefast.mchjong.client.ClientVariantModule`, then
implement `VariantDefinition`, `TablePayloadVariants.Variant` and
`ClientVariantDefinition` (or `ChineseClientDefinition` for Chinese-style tables).

## Language strings

Ship your translations in your own mod's language files. MChjong's shared screens
look up these keys, where `<key>` is your variant's lowercase key:

- `variant.mchjong.<key>` for the variant's name in lists;
- `<key>.mchjong.title` and `<key>.mchjong.results` for the table and results
  screen titles if the variant uses the Chinese table base;
- `<key>.mchjong.preset.<preset>` for the name of each Free Play equipment
  preset when the variant offers more than one, where `<preset>` is the part of
  the profile ID after the slash.

Use the `<key>.mchjong.` prefix for your other strings as well. The keys that
begin with `hong_kong.` in MChjong's language files show a complete set.

## Servers and removed variants

A server and its players need the same variant mods. When a player joins, the
server sends the names of its variants, and a client that lacks any of them
disconnects with a message that lists the missing names. A client may have
variants that the server does not; the lobby then offers only the server's
variants.

If a variant's mod is removed from a world, MChjong keeps that variant's data
without letting it affect anything else:

- a table in a match of that variant returns to its lobby and loses that match;
- statistics and replays of that variant are hidden and kept on disk, and they
  reappear when the mod is installed again;
- custom award sets in data packs that name the variant are skipped.
