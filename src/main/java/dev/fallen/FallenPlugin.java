package dev.fallen;

import dev.fallen.api.FallenAPI;
import dev.fallen.command.FallenCommand;
import dev.fallen.covenant.CovenantBridge;
import dev.fallen.core.DataStore;
import dev.fallen.core.DisguiseHook;
import dev.fallen.core.EssenceService;
import dev.fallen.core.FormManager;
import dev.fallen.core.LegacySigils;
import dev.fallen.core.Milestones;
import dev.fallen.core.Msg;
import dev.fallen.core.NightClock;
import dev.fallen.core.PassiveEffects;
import dev.fallen.core.SwitchService;
import dev.fallen.core.Tuning;
import dev.fallen.core.UnlockService;
import dev.fallen.core.UpgradeService;
import dev.fallen.listener.CombatListener;
import dev.fallen.listener.ControlListener;
import dev.fallen.listener.PlayerListener;
import dev.fallen.skill.DummyManager;
import dev.fallen.skill.HotbarManager;
import dev.fallen.form.fiend.MarkManager;
import dev.fallen.skill.SkillManager;
import dev.fallen.form.ghoul.StaggerManager;
import dev.fallen.skill.Targeting;
import dev.fallen.ui.ChoiceUi;
import dev.fallen.ui.FormsMenu;
import dev.fallen.ui.UpgradeMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class FallenPlugin extends JavaPlugin {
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
    private LegacySigils legacySigils;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Fallen Source License 2c: this credit must appear in the startup log
        getLogger().info("Fallen by koregous");
        msg = new Msg(this);
        tuning = new Tuning(this);
        store = new DataStore(this);
        clock = new NightClock(this);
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
        legacySigils = new LegacySigils(this);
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

        Bukkit.getServicesManager().register(FallenAPI.class, api, this, ServicePriority.Normal);
        if (CovenantBridge.present()) CovenantBridge.register(this);
        logNightSource();
        FallenCommand.register(this);

        forms.start();
        skills.start();
        marks.start();
        stagger.start();
        for (Player p : Bukkit.getOnlinePlayers()) forms.onJoin(p); // safe on /reload
    }

    @Override
    public void onDisable() {
        if (skills != null && skills.hollow() != null) skills.hollow().clearAll();
        if (forms != null) forms.shutdown();
        if (store != null) store.saveAll();
    }

    /**
     * Reloads config.yml. Returns true if {@code form.mode} changed: every effect was removed and every online
     * player re-synced for the new mode.
     */
    public boolean reload() {
        reloadConfig();
        boolean modeChanged = forms.onConfigReload();
        return modeChanged;
    }

    /** Says which night source is in use, and warns when the config asks for something that is not available. */
    private void logNightSource() {
        String raw = getConfig().getString("night.source", "world");
        if (raw != null && !raw.equalsIgnoreCase("world") && !raw.equalsIgnoreCase("covenant")) {
            getLogger().warning("night.source must be 'world' or 'covenant', got '" + raw + "'. Using world.");
        }
        if (clock.configuredSource().equals("covenant") && !CovenantBridge.present()) {
            getLogger().warning("night.source is 'covenant' but FallenCovenant is not enabled: using world time instead.");
        }
        getLogger().info(clock.covenantSource() ? "Night source: FallenCovenant."
                : "Night source: world time (ticks 12000 to 24000).");
    }

    public Msg msg() { return msg; }
    public Tuning tuning() { return tuning; }
    public DataStore store() { return store; }
    public NightClock clock() { return clock; }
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
    public LegacySigils legacySigils() { return legacySigils; }
}
