package io.github.jodosh.bucketsvspoons;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.function.BiConsumer;

/**
 * Bedrock-only team picker, using Floodgate's native forms. This class is only loaded when
 * Floodgate is installed, so the plugin still runs (Java-only) without it.
 */
public final class BedrockForms {

    private final Plugin plugin;
    private final FloodgateApi api = FloodgateApi.getInstance();

    public BedrockForms(Plugin plugin) {
        this.plugin = plugin;
    }

    public boolean isBedrock(Player p) {
        return api.isFloodgatePlayer(p.getUniqueId());
    }

    public void sendTeamForm(Player p, Settings settings, BiConsumer<Player, Team> onPick) {
        Team[] teams = Team.values();
        SimpleForm.Builder form = SimpleForm.builder()
                .title("Buckets v Spoons")
                .content("Pick your team. You can switch later.");
        for (Team t : teams) form.button(settings.team(t).displayName());
        form.validResultHandler(response -> {
            int i = response.clickedButtonId();
            if (i < 0 || i >= teams.length) return;
            // Form answers arrive on a network thread; do the work on the server thread.
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) onPick.accept(p, teams[i]);
            });
        });
        api.sendForm(p.getUniqueId(), form.build());
    }
}
