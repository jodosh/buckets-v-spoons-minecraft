package io.github.jodosh.bucketsvspoons;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class BucketsVSpoons extends JavaPlugin {

    private Settings settings;
    private GameData data;
    private Boxes boxes;
    private Teams teams;
    private BukkitTask drainTask;
    private BukkitTask saveTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new Settings(getConfig(), getLogger());

        data = new GameData(getDataFolder().toPath(), getLogger());
        data.load();

        BedrockForms bedrock = null;
        if (Bukkit.getPluginManager().isPluginEnabled("floodgate")) {
            bedrock = new BedrockForms(this);
            getLogger().info("Floodgate found: Bedrock players get a team-picker form.");
        } else {
            getLogger().info("Floodgate not found: Bedrock players use /bvs join or join blocks.");
        }

        boxes = new Boxes(data, settings, getLogger());
        teams = new Teams(this, data, settings, bedrock);
        teams.setUpScoreboardTeams();
        Bukkit.getOnlinePlayers().forEach(teams::applyScoreboard);

        getServer().getPluginManager().registerEvents(new GameListener(data, boxes, teams, () -> settings), this);

        PluginCommand cmd = getCommand("bvs");
        if (cmd != null) {
            WorldSetup setup = new WorldSetup(this, data, boxes, () -> settings, getLogger());
            BvsCommand handler = new BvsCommand(this, data, boxes, teams, () -> settings, setup, bedrock);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        startTasks();
        boxes.updateAllSigns();
    }

    private void startTasks() {
        if (drainTask != null) drainTask.cancel();
        if (saveTask != null) saveTask.cancel();
        long drain = settings.drainIntervalTicks();
        drainTask = Bukkit.getScheduler().runTaskTimer(this, boxes::drainAll, drain, drain);
        long save = settings.saveIntervalSeconds() * 20L;
        saveTask = Bukkit.getScheduler().runTaskTimer(this, data::saveScoresIfDirty, save, save);
    }

    /** /bvs reload: re-read config.yml. Game data and scores are untouched. */
    public void reloadSettings() {
        reloadConfig();
        settings = new Settings(getConfig(), getLogger());
        boxes.setSettings(settings);
        teams.setSettings(settings);
        startTasks();
        boxes.updateAllSigns();
    }

    @Override
    public void onDisable() {
        if (data != null) {
            if (boxes != null) boxes.drainAll(); // count anything still sitting in a box
            data.close();
        }
    }
}
