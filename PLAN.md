# Buckets v Spoons: plugin plan

Status: v0.2.0 tagged 2026-12-03 (adds `/bvs setup`, shulker-box counting, stone shovels for Spoons). v0.1.0 released 2026-11-29. Smoke-tested on local Paper 26.3 servers; real-player testing under way. Last updated 2026-12-03.

## What it is

A **Paper server plugin** (not a mod) for a Geyser/Floodgate server, so Java and Bedrock
players can play together. Bedrock clients can't load mods, so everything runs on the server.

Two teams, **Buckets** and **Spoons**, race to deliver their item to their team's **deposit box**.
Teams are expected to build auto-crafting factories (crafters, hopper chains) to outproduce each other.

Hosting: **Apex Hosting**, within the next few weeks (no firm date), on **Paper 26.3**.
Bedrock needs Apex's extra UDP port.

Out of scope: **PvP**. The server admins already turn it off for the whole server, and the plugin
doesn't touch it.

## Teams

- Players pick a team themselves. Three ways in, all doing the same thing:
  - **Lobby:** two portals or pressure plates (Buckets / Spoons). Identical on Java and Bedrock.
  - **Bedrock form:** a native two-button pop-up via the Floodgate API on first join.
    Java players get clickable chat buttons instead.
  - **Command:** `/bvs join buckets|spoons`.
- Uses vanilla scoreboard teams, so names show in team colours with a chat prefix.
- Saved by player UUID (Floodgate gives Bedrock players stable UUIDs), so it survives restarts.
- **Players can switch teams whenever they like.** The community already sorted itself into teams
  as a long-running in-joke, so there are no size caps or auto-balancing.
- Admin: `/bvs team set <player> <team>`.
- Join blocks: `/bvs setjoin <team>` while looking at a pressure plate, button or sign.

## Deposit boxes

- **A box is a barrel or a double chest.** A double chest has 8 sides to feed into (a barrel has 5),
  so teams have room for several feeder lines. Both halves need bedrock underneath and both are protected.
  Single chests are refused: someone could add a second half that isn't on bedrock.
  `/bvs setbox` checks all of this.
- Chests won't open with a solid block on top. Decided 2026-11-29: **no rule against that**.
  Automated feeding and emptying still work on a blocked chest.
- Tip: put the score sign on a nearby block, not on the box, so every side stays free for feeders.
- **Automatic setup (`/bvs setup`, added 2026-12-03):** places both boxes for the admin. Decisions:
  - Each box goes 250–1,000 blocks from the admin (configurable), the two in opposite directions give or take
    15° each, on the surface: a double chest on bedrock, with a spruce sign about 10 blocks away facing it.
  - Spots must be dry, solid, level ground (no water, lava, ice or tree trunks), inside the world border.
    It tries 24 spots per box; nothing is placed until both are found.
  - Far chunks are loaded or generated in the background (Paper async chunk loading), so the server doesn't freeze.
  - The admin chooses **show** (coordinates and a teleport link, for testing) or **secret** (for the event).
    Secret locations are kept out of `/bvs info` and the server log.
  - It **refuses if either team already has a box**. `/bvs unset <team>` removes a box and sign without
    having to find them; the old blocks stay as ordinary blocks.
  - Scores are untouched; reset them separately.
- **Setup by hand:** admins place one box per team at random spots in the world. Finding your
  team's box is the first part of the game. An admin looks at the container and runs
  `/bvs setbox <team>`. The plugin tags the block, and the tag survives restarts.
- **The box goes on a bedrock block.** Hoppers and hopper minecarts can only pull from the block
  above them, so with bedrock underneath nothing can steal from the box.
- **Emptied on a timer:** about once a second, the plugin empties both boxes.
  - It counts the box's team item and **deletes everything** in the box, counted or not.
    Nothing can clog it, and nothing can be withdrawn and deposited again.
  - Every way in counts the same: by hand, by hopper, or by a crafter firing straight into it.
  - **No hook on hopper transfers.** The plugin only reads two inventories once a second, so it
    adds no cost to other hoppers or farms.
- **Credit goes to the box's team**, no matter who puts the item in. A Spoons player dropping buckets
  into the Buckets box helps Buckets. Anything that isn't the box's item is deleted.
- **Protection covers only the box, its bedrock and its sign.** They can't be broken, blown up or
  moved by pistons. The area around the box is **not** protected, so teams can build hoppers and
  crafters right up against it.
- **No chat announcement** for scoring: it would be too chatty.

## What counts (configurable)

```yaml
teams:
  buckets:
    items: [BUCKET]          # empty buckets only, no water, lava or milk
  spoons:
    items: [STONE_SHOVEL]    # decided 2026-12-03 (was wooden)
```

**Shulker boxes count their contents.** A shulker box put in a box scores every counted item inside it,
and the shulker box itself is deleted with everything else (decided 2026-12-03). The plugin only looks inside
when a shulker box is actually in the box, so there's no cost the rest of the time. Bundles are not opened:
a bundle holds only 16 buckets, no more than one inventory slot.

**Counting is by item type only.** Durability, enchantments and names are ignored, so a
half-used shovel counts the same as a new one.

Both lists are in `config.yml` and can be reloaded with `/bvs reload` without a restart.

## Score signs

- A sign near each box shows the score. The admin looks at it and runs `/bvs setsign <team>`.
- The plugin rewrites the sign only when that team's count changes, so it costs nothing in between.
- The sign is waxed, so players can't edit it, and protected like the box.
- Suggested layout:

  ```
  BUCKETS
  1,234
  delivered
  ```

- Bedrock renders signs normally through Geyser.

## Scores

- **One running score per team** for the whole event, with no rounds or timer.
- Saved to a file in the plugin folder when they change (written in batches), so a crash or restart
  doesn't lose them.
- Admin: `/bvs score`, `/bvs score set <team> <n>`, `/bvs score reset`.
- Possible later: a sidebar or boss bar, and a JSON feed for a stream overlay.

## Lag

- The plugin itself costs almost nothing: no per-tick world scans and no hopper hooks.
- The real risk is the farms that feed the factories (villagers, iron golems, tree farms).
  Decision: **rely on Paper's config limits** (per-chunk mob caps, entity limits).
- Before the event, pre-generate the world with Chunky and set a world border.

## Build

- Java (Paper 26.x needs Java 25), Gradle, Paper API, plus the Floodgate API for the Bedrock form.
- Test locally on a Paper + Geyser + Floodgate server with both a Java and a Bedrock client before
  uploading the jar to Apex.

## Decisions log (2026-11-29)

- Paper 26.3 on Apex Hosting.
- Count by item type, ignoring durability.
- Players can switch teams freely.
- PvP is out of scope (off server-wide already).
- One running score.
- No area protection around boxes: it would block teams building automation into them.
- Spoons count stone shovels (decided 2026-12-03, replacing wooden). Other shovels can be added in config.

## Testing

`scripts/test-server.sh` builds the jar and starts a throwaway Paper 26.3 + Geyser + Floodgate
server in Podman (world in `run/`, ignored by git). Java: `localhost:25565`. Bedrock: this machine, port 19132.
`scripts/test-server.sh console bvs info` runs console commands; `stop` / `wipe` clean up.

Smoke-tested 2026-11-29 from the console: counting (16 buckets counted; dirt, water bucket and shovel
deleted, not counted), damaged shovels count, hopper feeding, sign text and waxing, TNT next to the box,
score set/reset, scores surviving a restart, loading with and without Floodgate.
Also a double-chest box (both halves counted and emptied) and an old-format barrel box still loading.
Tested 2026-12-03: shulker boxes in a box (buckets inside counted, other items and an empty shulker box
counted as 0, coloured shulker boxes work): 32 + 3 loose + 16 = 51.
Tested 2026-12-03 on normal terrain: `/bvs setup show` from the console put boxes 922 and 790 blocks out,
177° apart, each on two bedrock blocks with a joined double chest, clear space above, and a spruce score sign
9–10 blocks away. Deposits counted (stone shovels yes, wooden no). Refusal with existing boxes, `/bvs unset <team>`,
and secret mode (hidden in `/bvs info` and in the "no longer a container" warning) all worked.
Not yet tested: real players (team prompt, Bedrock form, join blocks, opening a box by hand, pistons).
