package io.github.jodosh.bucketsvspoons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Barrel;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/** /bvs: join and score for everyone; setup and fixes for admins (bvs.admin). */
public final class BvsCommand implements TabExecutor {

    private static final int REACH = 6;

    private final BucketsVSpoons plugin;
    private final GameData data;
    private final Boxes boxes;
    private final Teams teams;
    private final Supplier<Settings> settings;
    private final WorldSetup setup;
    /** Set when Floodgate is installed; null otherwise. */
    private final BedrockForms bedrock;

    public BvsCommand(BucketsVSpoons plugin, GameData data, Boxes boxes, Teams teams, Supplier<Settings> settings,
                      WorldSetup setup, BedrockForms bedrock) {
        this.plugin = plugin;
        this.data = data;
        this.boxes = boxes;
        this.teams = teams;
        this.settings = settings;
        this.setup = setup;
        this.bedrock = bedrock;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        boolean admin = s.hasPermission("bvs.admin");
        switch (sub) {
            case "join" -> join(s, a);
            case "score" -> {
                if (a.length >= 2 && admin) scoreAdmin(s, a);
                else showScore(s);
            }
            case "setbox" -> { if (requireAdmin(s)) setBox(s, a); }
            case "setsign" -> { if (requireAdmin(s)) setSign(s, a); }
            case "setjoin" -> { if (requireAdmin(s)) setJoin(s, a); }
            case "setup" -> { if (requireAdmin(s)) setup(s, a); }
            case "unset" -> { if (requireAdmin(s)) unset(s, a); }
            case "team" -> { if (requireAdmin(s)) teamAdmin(s, a); }
            case "info" -> { if (requireAdmin(s)) info(s); }
            case "reload" -> {
                if (requireAdmin(s)) {
                    plugin.reloadSettings();
                    ok(s, "Config reloaded.");
                }
            }
            default -> help(s, admin);
        }
        return true;
    }

    // ---- everyone ----

    private void join(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            err(s, "Only players can join a team. Use /bvs team set <player> <team>.");
            return;
        }
        if (a.length < 2) {
            teams.prompt(p);
            return;
        }
        Optional<Team> t = Team.parse(a[1]);
        if (t.isEmpty()) {
            err(s, "No team called '" + a[1] + "'. Try buckets or spoons.");
            return;
        }
        if (!teams.join(p, t.get())) {
            info(s, "You're already on " + settings.get().team(t.get()).displayName() + ".");
        }
    }

    private void showScore(CommandSender s) {
        Component msg = Component.text("Score: ", NamedTextColor.GRAY);
        boolean first = true;
        for (Team t : Team.values()) {
            Settings.TeamSettings ts = settings.get().team(t);
            if (!first) msg = msg.append(Component.text("  vs  ", NamedTextColor.DARK_GRAY));
            first = false;
            msg = msg.append(Component.text(ts.displayName() + " " + data.score(t), ts.color()));
        }
        s.sendMessage(msg);
    }

    // ---- admin: setup ----

    private void setBox(CommandSender s, String[] a) {
        Player p = player(s);
        Team t = teamArg(s, a, 1);
        if (p == null || t == null) return;
        Block b = p.getTargetBlockExact(REACH);
        Box box = b == null ? null : boxFrom(s, b);
        if (box == null) return;
        for (BlockKey k : box.blocks()) {
            Block block = k.blockIfLoaded();
            if (block == null || block.getRelative(0, -1, 0).getType() != Material.BEDROCK) {
                err(s, box.isDouble()
                        ? "Both halves of the chest need bedrock underneath, so hoppers can't pull from them."
                        : "Put the barrel on a bedrock block first, so hoppers can't pull from it.");
                return;
            }
            Optional<Team> other = data.boxAt(k).filter(x -> x != t);
            if (other.isPresent()) {
                err(s, "That's already the " + other.get().id() + " box.");
                return;
            }
        }
        data.setBox(t, box);
        data.setHidden(t, false); // placed by hand, so the admin knows where it is anyway
        boxes.drain(t); // anything already in it is cleared now, and doesn't count
        ok(s, settings.get().team(t).displayName() + " box set: " + box + ".");
    }

    /** A barrel, or both halves of a double chest. Tells the admin why if the block can't be a box. */
    private Box boxFrom(CommandSender s, Block b) {
        if (b.getState() instanceof Barrel) return Box.of(BlockKey.of(b));
        if (b.getState() instanceof Chest chest) {
            InventoryHolder holder = chest.getInventory().getHolder();
            if (holder instanceof DoubleChest dc
                    && dc.getLeftSide() instanceof Chest left && dc.getRightSide() instanceof Chest right) {
                return Box.of(BlockKey.of(left.getBlock()), BlockKey.of(right.getBlock()));
            }
            err(s, "Single chests can't be boxes: someone could add a second half that isn't on bedrock. "
                    + "Use a double chest or a barrel.");
            return null;
        }
        err(s, "Look at a barrel or a double chest (within " + REACH + " blocks).");
        return null;
    }

    private void setSign(CommandSender s, String[] a) {
        Player p = player(s);
        Team t = teamArg(s, a, 1);
        if (p == null || t == null) return;
        Block b = p.getTargetBlockExact(REACH);
        if (b == null || !Boxes.isSign(b.getState())) {
            err(s, "Look at a sign (within " + REACH + " blocks).");
            return;
        }
        data.setSign(t, new GameData.SignSpot(BlockKey.of(b), Boxes.supportOf(b)));
        boxes.updateSign(t);
        ok(s, settings.get().team(t).displayName() + " score sign set.");
    }

    private void setJoin(CommandSender s, String[] a) {
        Player p = player(s);
        Team t = teamArg(s, a, 1);
        if (p == null || t == null) return;
        Block b = p.getTargetBlockExact(REACH);
        if (b == null) {
            err(s, "Look at a pressure plate, button or sign (within " + REACH + " blocks).");
            return;
        }
        data.setJoinBlock(BlockKey.of(b), t);
        ok(s, "Stepping on or clicking that " + b.getType().getKey().getKey()
                + " now joins " + settings.get().team(t).displayName() + ".");
    }

    /**
     * /bvs setup [show|secret]: place both boxes and signs automatically. Asks whether to show the
     * admin where they went if neither is given.
     */
    private void setup(CommandSender s, String[] a) {
        Player p = s instanceof Player pl ? pl : null;
        if (p != null && p.getWorld().getEnvironment() != World.Environment.NORMAL) {
            err(s, "Run this in the overworld.");
            return;
        }
        List<String> taken = Arrays.stream(Team.values()).filter(t -> data.box(t).isPresent()).map(Team::id).toList();
        if (!taken.isEmpty()) {
            err(s, "There's already a " + String.join(" and a ", taken) + " box. Remove "
                    + (taken.size() > 1 ? "them" : "it") + " first with /bvs unset <team> "
                    + "(the old blocks stay in the world as ordinary blocks).");
            return;
        }
        if (setup.running()) {
            err(s, "Setup is already running. Wait for it to finish.");
            return;
        }
        String mode = a.length >= 2 ? a[1].toLowerCase(Locale.ROOT) : "";
        if (!mode.equals("show") && !mode.equals("secret")) {
            if (p != null && mode.isEmpty()) askSetupMode(p);
            else err(s, p != null ? "Usage: /bvs setup [show|secret]"
                    : "Usage from the console: /bvs setup <show|secret> <x> <z> (around that spot in the overworld)");
            return;
        }
        World w;
        double x;
        double z;
        if (p != null) {
            w = p.getWorld();
            x = p.getLocation().getX();
            z = p.getLocation().getZ();
        } else {
            w = Bukkit.getWorlds().stream().filter(x0 -> x0.getEnvironment() == World.Environment.NORMAL)
                    .findFirst().orElse(null);
            if (w == null || a.length < 4) {
                err(s, "Usage from the console: /bvs setup <show|secret> <x> <z>");
                return;
            }
            try {
                x = Double.parseDouble(a[2]);
                z = Double.parseDouble(a[3]);
            } catch (NumberFormatException e) {
                err(s, "x and z must be numbers.");
                return;
            }
        }
        setup.run(s, w, x, z, mode.equals("show"));
    }

    private void askSetupMode(Player p) {
        Settings.SetupSettings ss = settings.get().setup();
        String q = "Place both boxes " + ss.minDistance() + "-" + ss.maxDistance()
                + " blocks from you, in opposite directions. "
                + "Do you want to be told where they are?";
        if (bedrock != null && bedrock.isBedrock(p)) {
            bedrock.sendChoice(p, q, List.of("Show me where", "Keep it secret"),
                    (player, i) -> player.performCommand("bvs setup " + (i == 0 ? "show" : "secret")));
            return;
        }
        p.sendMessage(Component.text(q + " ", NamedTextColor.GRAY)
                .append(Component.text("[Show me where]", NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.runCommand("/bvs setup show"))
                        .hoverEvent(HoverEvent.showText(Component.text("For testing: you'll get the coordinates"))))
                .append(Component.text("  "))
                .append(Component.text("[Keep it secret]", NamedTextColor.GOLD)
                        .clickEvent(ClickEvent.runCommand("/bvs setup secret"))
                        .hoverEvent(HoverEvent.showText(Component.text("For the event: nobody is told, not even you")))));
    }

    /** /bvs unset <team>: forget that team's box and sign wherever they are. Otherwise, the block looked at. */
    private void unset(CommandSender s, String[] a) {
        if (a.length >= 2) {
            Team t = teamArg(s, a, 1);
            if (t == null) return;
            if (data.box(t).isEmpty() && data.sign(t).isEmpty()) {
                info(s, t.id() + " has no box or score sign set.");
                return;
            }
            data.removeBox(t);
            data.removeSign(t);
            ok(s, "Removed the " + t.id() + " box and score sign. The blocks are still in the world, "
                    + "now ordinary blocks.");
            return;
        }
        Player p = player(s);
        if (p == null) return;
        Block b = p.getTargetBlockExact(REACH);
        if (b == null) {
            err(s, "Look at a box, score sign or join block.");
            return;
        }
        BlockKey k = BlockKey.of(b);
        boolean any = false;
        for (Team t : Team.values()) {
            if (data.box(t).map(x -> x.containsOrBelow(k)).orElse(false)) {
                data.removeBox(t);
                ok(s, "Removed the " + t.id() + " box. It's an ordinary container again.");
                any = true;
            }
            if (data.sign(t).map(x -> x.sign().equals(k) || k.equals(x.support())).orElse(false)) {
                data.removeSign(t);
                ok(s, "Removed the " + t.id() + " score sign.");
                any = true;
            }
        }
        if (data.removeJoinBlock(k)) {
            ok(s, "Removed that join block.");
            any = true;
        }
        if (!any) err(s, "That block isn't a box, score sign or join block.");
    }

    // ---- admin: teams and scores ----

    private void teamAdmin(CommandSender s, String[] a) {
        // /bvs team set <player> <team>
        if (a.length < 4 || !a[1].equalsIgnoreCase("set")) {
            err(s, "Usage: /bvs team set <player> <team>");
            return;
        }
        Team t = teamArg(s, a, 3);
        if (t == null) return;
        Player online = Bukkit.getPlayerExact(a[2]);
        if (online != null) {
            if (!teams.join(online, t)) info(s, online.getName() + " is already on " + t.id() + ".");
            else ok(s, online.getName() + " is now on " + t.id() + ".");
            return;
        }
        OfflinePlayer off = Bukkit.getOfflinePlayerIfCached(a[2]);
        if (off == null) {
            err(s, "No player called '" + a[2] + "' has been on this server.");
            return;
        }
        data.setTeam(off.getUniqueId(), t);
        ok(s, a[2] + " will be on " + t.id() + " next time they join.");
    }

    private void scoreAdmin(CommandSender s, String[] a) {
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "set" -> {
                Team t = teamArg(s, a, 2);
                if (t == null) return;
                if (a.length < 4) {
                    err(s, "Usage: /bvs score set <team> <number>");
                    return;
                }
                try {
                    long n = Long.parseLong(a[3]);
                    data.setScore(t, n);
                    boxes.updateSign(t);
                    ok(s, t.id() + " score set to " + data.score(t) + ".");
                } catch (NumberFormatException e) {
                    err(s, "'" + a[3] + "' isn't a whole number.");
                }
            }
            case "reset" -> {
                if (a.length < 3 || !a[2].equalsIgnoreCase("confirm")) {
                    err(s, "This sets both scores to 0. Type /bvs score reset confirm to do it.");
                    return;
                }
                for (Team t : Team.values()) data.setScore(t, 0);
                boxes.updateAllSigns();
                ok(s, "Both scores reset to 0.");
            }
            default -> showScore(s);
        }
    }

    private void info(CommandSender s) {
        for (Team t : Team.values()) {
            Settings.TeamSettings ts = settings.get().team(t);
            s.sendMessage(Component.text(ts.displayName() + ": ", ts.color())
                    .append(Component.text("score " + data.score(t)
                            + ", players " + data.playerCount(t)
                            + ", box " + data.box(t).map(b -> data.isHidden(t) ? "set (location secret)" : b.toString()).orElse("not set")
                            + ", sign " + data.sign(t).map(x -> data.isHidden(t) ? "set (location secret)" : x.sign().toString()).orElse("not set")
                            + ", counts " + ts.items(), NamedTextColor.GRAY)));
        }
        s.sendMessage(Component.text("Join blocks: " + data.joinBlocks().size(), NamedTextColor.GRAY));
    }

    private void help(CommandSender s, boolean admin) {
        List<String> lines = new ArrayList<>(List.of(
                "/bvs join [buckets|spoons] - pick or switch team",
                "/bvs score - show the score"));
        if (admin) {
            lines.addAll(List.of(
                    "/bvs setbox <team> - look at a barrel or double chest on bedrock",
                    "/bvs setsign <team> - look at a sign",
                    "/bvs setjoin <team> - look at a plate/button/sign",
                    "/bvs setup [show|secret] - place both boxes and signs around you",
                    "/bvs unset [team] - a team's box and sign, or what you look at",
                    "/bvs team set <player> <team>",
                    "/bvs score set <team> <n> | reset confirm",
                    "/bvs info | reload"));
        }
        s.sendMessage(Component.text("Buckets v Spoons", NamedTextColor.GOLD));
        for (String l : lines) s.sendMessage(Component.text(l, NamedTextColor.GRAY));
    }

    // ---- helpers ----

    private Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        err(s, "Run this in game: it uses the block you're looking at.");
        return null;
    }

    private Team teamArg(CommandSender s, String[] a, int i) {
        if (a.length <= i) {
            err(s, "Say which team: buckets or spoons.");
            return null;
        }
        Optional<Team> t = Team.parse(a[i]);
        if (t.isEmpty()) err(s, "No team called '" + a[i] + "'. Try buckets or spoons.");
        return t.orElse(null);
    }

    private boolean requireAdmin(CommandSender s) {
        if (s.hasPermission("bvs.admin")) return true;
        err(s, "You don't have permission to do that.");
        return false;
    }

    private static void ok(CommandSender s, String m) {
        s.sendMessage(Component.text(m, NamedTextColor.GREEN));
    }

    private static void info(CommandSender s, String m) {
        s.sendMessage(Component.text(m, NamedTextColor.GRAY));
    }

    private static void err(CommandSender s, String m) {
        s.sendMessage(Component.text(m, NamedTextColor.RED));
    }

    // ---- tab completion ----

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        boolean admin = s.hasPermission("bvs.admin");
        List<String> teamIds = Arrays.stream(Team.values()).map(Team::id).toList();
        List<String> out;
        if (a.length == 1) {
            out = admin
                    ? List.of("join", "score", "setup", "setbox", "setsign", "setjoin", "unset", "team", "info", "reload")
                    : List.of("join", "score");
        } else {
            String sub = a[0].toLowerCase(Locale.ROOT);
            out = switch (sub) {
                case "join" -> a.length == 2 ? teamIds : List.of();
                case "setbox", "setsign", "setjoin", "unset" -> admin && a.length == 2 ? teamIds : List.of();
                case "setup" -> admin && a.length == 2 ? List.of("show", "secret") : List.of();
                case "team" -> !admin ? List.<String>of() : switch (a.length) {
                    case 2 -> List.of("set");
                    case 3 -> Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
                    case 4 -> teamIds;
                    default -> List.<String>of();
                };
                case "score" -> !admin ? List.<String>of() : switch (a.length) {
                    case 2 -> List.of("set", "reset");
                    case 3 -> a[1].equalsIgnoreCase("set") ? teamIds
                            : a[1].equalsIgnoreCase("reset") ? List.of("confirm") : List.<String>of();
                    default -> List.<String>of();
                };
                default -> List.of();
            };
        }
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}
