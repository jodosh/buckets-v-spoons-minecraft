package io.github.jodosh.bucketsvspoons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;

import java.util.Optional;

/**
 * Puts players on teams. Uses vanilla scoreboard teams on the main scoreboard, so names show in the
 * team colour with a prefix on both Java and Bedrock. Doesn't touch PvP or friendly fire.
 */
public final class Teams {

    private final Plugin plugin;
    private final GameData data;
    private Settings settings;
    /** Set when Floodgate is installed; null otherwise. */
    private final BedrockForms bedrock;

    public Teams(Plugin plugin, GameData data, Settings settings, BedrockForms bedrock) {
        this.plugin = plugin;
        this.data = data;
        this.settings = settings;
        this.bedrock = bedrock;
    }

    public void setSettings(Settings settings) {
        this.settings = settings;
        setUpScoreboardTeams();
        for (Player p : Bukkit.getOnlinePlayers()) applyScoreboard(p);
    }

    private static String scoreboardName(Team t) {
        return "bvs_" + t.id();
    }

    public void setUpScoreboardTeams() {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Team t : Team.values()) {
            org.bukkit.scoreboard.Team st = sb.getTeam(scoreboardName(t));
            if (st == null) st = sb.registerNewTeam(scoreboardName(t));
            Settings.TeamSettings ts = settings.team(t);
            st.displayName(Component.text(ts.displayName(), ts.color()));
            st.color(ts.color());
            st.prefix(Component.text("[" + ts.displayName() + "] ", ts.color()));
        }
    }

    /** Put the player in the scoreboard team matching their saved team (or none). */
    public void applyScoreboard(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Optional<Team> team = data.teamOf(p.getUniqueId());
        for (Team t : Team.values()) {
            org.bukkit.scoreboard.Team st = sb.getTeam(scoreboardName(t));
            if (st == null) continue;
            boolean member = team.isPresent() && team.get() == t;
            if (member && !st.hasEntry(p.getName())) st.addEntry(p.getName());
            if (!member && st.hasEntry(p.getName())) st.removeEntry(p.getName());
        }
    }

    public Optional<Team> teamOf(Player p) {
        return data.teamOf(p.getUniqueId());
    }

    /** Join (or switch to) a team. Returns false if they were already on it. */
    public boolean join(Player p, Team t) {
        if (data.teamOf(p.getUniqueId()).orElse(null) == t) return false;
        data.setTeam(p.getUniqueId(), t);
        applyScoreboard(p);
        Settings.TeamSettings ts = settings.team(t);
        p.sendMessage(Component.text("You're on team ", NamedTextColor.GRAY)
                .append(Component.text(ts.displayName(), ts.color(), TextDecoration.BOLD))
                .append(Component.text("! Find your team's box and fill it.", NamedTextColor.GRAY)));
        return true;
    }

    /** Ask the player to pick a team: a form on Bedrock, clickable chat on Java. */
    public void prompt(Player p) {
        if (bedrock != null && bedrock.isBedrock(p)) {
            bedrock.sendTeamForm(p, settings, (player, team) -> join(player, team));
            return;
        }
        Component msg = Component.text("Pick your team: ", NamedTextColor.GRAY);
        boolean first = true;
        for (Team t : Team.values()) {
            Settings.TeamSettings ts = settings.team(t);
            if (!first) msg = msg.append(Component.text("  or  ", NamedTextColor.DARK_GRAY));
            first = false;
            msg = msg.append(Component.text("[" + ts.displayName() + "]", ts.color(), TextDecoration.BOLD)
                    .clickEvent(ClickEvent.runCommand("/bvs join " + t.id()))
                    .hoverEvent(HoverEvent.showText(Component.text("Join " + ts.displayName()))));
        }
        p.sendMessage(msg);
    }

    public void promptLater(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && data.teamOf(p.getUniqueId()).isEmpty()) prompt(p);
        }, 40L);
    }
}
