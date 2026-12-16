package koregous.fallen;

import koregous.fallen.api.FallenAPI;
import koregous.fallen.command.FallenCommand;
import koregous.fallen.config.ConfigLoader;
import koregous.fallen.core.DataStore;
import koregous.fallen.core.DisguiseHook;
import koregous.fallen.progression.EssenceService;
import koregous.fallen.core.FormManager;
import koregous.fallen.progression.Milestones;
import koregous.fallen.config.Msg;
import koregous.fallen.core.NightClock;
import koregous.fallen.core.PassiveEffects;
import koregous.fallen.progression.SwitchService;
import koregous.fallen.config.Tuning;
import koregous.fallen.progression.UnlockService;
import koregous.fallen.progression.UpgradeService;
import koregous.fallen.fx.Fx;
import koregous.fallen.listener.CombatListener;
import koregous.fallen.listener.ControlListener;
import koregous.fallen.listener.PlayerListener;
import koregous.fallen.skill.DummyManager;
import koregous.fallen.skill.HotbarManager;
import koregous.fallen.form.fiend.MarkManager;
import koregous.fallen.skill.SkillManager;
import koregous.fallen.form.ghoul.StaggerManager;
import koregous.fallen.skill.Targeting;
import koregous.fallen.ui.ChoiceUi;
import koregous.fallen.ui.FormsMenu;
import koregous.fallen.ui.UpgradeMenu;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class FallenPlugin extends JavaPlugin {
    private ConfigLoader configLoader;
    private Msg msg;
    private Tuning tuning;
    private DataStore store;
    private NightClock clock;
    private FallenAPI api;
    private Milestones milestones;
    private DisguiseHook disguises;
    private PassiveEffects passives;
    private Targeting targeting;
    private MarkManager marks;
    private StaggerManager stagger;
    private DummyManager dummies;
    private EssenceService essence;
    private UpgradeService upgrades;
    private UnlockService unlocks;
    private SkillManager skills;
    private HotbarManager hotbar;
    private FormManager forms;
    private UpgradeMenu menu;
    private FormsMenu formsMenu;
    private ChoiceUi choiceUi;
    private SwitchService switches;
    private Fx fx;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("combat.yml", false);
        saveResource("messages.yml", false);
        saveResource("forms/lycan.yml", false);
        saveResource("forms/fiend.yml", false);
        saveResource("forms/frostling.yml", false);
        saveResource("forms/wraith.yml", false);
        saveResource("forms/draugr.yml", false);
        saveResource("forms/hollow.yml", false);
        saveResource("forms/ghoul.yml", false);
        saveResource("forms/harpy.yml", false);
        configLoader = new ConfigLoader(this);
        configLoader.load();
        // Fallen Source License 2c: this credit must appear in the startup log
        getLogger().info("Fallen by koregous");
        msg = new Msg(this);
        tuning = new Tuning(this);
        store = new DataStore(this);
        clock = new NightClock(this);
        fx = new Fx(this);
        fx.start();
        api = new FallenAPI(this);
        milestones = new Milestones(this);
        disguises = new DisguiseHook(this);
        passives = new PassiveEffects(this);
        targeting = new Targeting(this);
        marks = new MarkManager(this);
        stagger = new StaggerManager(this);
        dummies = new DummyManager(this);
        essence = new EssenceService(this);
        upgrades = new UpgradeService(this);
        unlocks = new UnlockService(this);
        switches = new SwitchService(this);
        skills = new SkillManager(this);
        hotbar = new HotbarManager(this);
        forms = new FormManager(this);
        menu = new UpgradeMenu(this);
        formsMenu = new FormsMenu(this);
        choiceUi = new ChoiceUi(this);

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(new PlayerListener(this), this);
        pm.registerEvents(new ControlListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(menu, this);
        pm.registerEvents(formsMenu, this);
        pm.registerEvents(dummies, this);

        Bukkit.getServicesManager().register(FallenAPI.class, api, this, ServicePriority.Normal);
        logTargeting();
        FallenCommand.register(this);

        forms.start();
        skills.start();
        marks.start();
        stagger.start();
        dummies.start();
        for (Player p : Bukkit.getOnlinePlayers()) forms.onJoin(p); // safe on /reload
    }

    @Override
    public void onDisable() {
        if (fx != null) fx.shutdown();
        if (skills != null && skills.hollow() != null) skills.hollow().clearAll();
        if (forms != null) forms.shutdown();
        if (store != null) store.saveAll();
    }

    @Override
    public FileConfiguration getConfig() {
        return configLoader.getConfig();
    }

    /**
     * Reloads config.yml. Returns true if {@code form.mode} changed: every effect was removed and every online
     * player re-synced for the new mode.
     */
    public boolean reload() {
        configLoader.load();
        boolean modeChanged = forms.onConfigReload();
        logTargeting();
        return modeChanged;
    }

    /** Prints what skills may hit, and warns when players are targeted but a world has PvP off. */
    private void logTargeting() {
        getLogger().info("Skill targeting: " + targeting.summary() + ". Change with /forms admin targeting.");
        if (getConfig().getBoolean("targeting.players", false)) {
            var off = targeting.pvpOffWorlds();
            if (!off.isEmpty()) {
                getLogger().warning("targeting.players is on, but PvP is off in: " + String.join(", ", off)
                        + ". Skills cannot hit players there until PvP is enabled.");
            }
        }
    }

    public Msg msg() { return msg; }
    public Tuning tuning() { return tuning; }
    public DataStore store() { return store; }
    public NightClock clock() { return clock; }
    public Fx fx() { return fx; }
    public FallenAPI api() { return api; }
    public Milestones milestones() { return milestones; }
    public DisguiseHook disguises() { return disguises; }
    public PassiveEffects passives() { return passives; }
    public Targeting targeting() { return targeting; }
    public MarkManager marks() { return marks; }
    public StaggerManager stagger() { return stagger; }
    public DummyManager dummies() { return dummies; }
    public EssenceService essence() { return essence; }
    public UpgradeService upgrades() { return upgrades; }
    public UnlockService unlocks() { return unlocks; }
    public SkillManager skills() { return skills; }
    public HotbarManager hotbar() { return hotbar; }
    public FormManager forms() { return forms; }
    public UpgradeMenu menu() { return menu; }
    public FormsMenu formsMenu() { return formsMenu; }
    public ChoiceUi choiceUi() { return choiceUi; }
    public SwitchService switches() { return switches; }
}
