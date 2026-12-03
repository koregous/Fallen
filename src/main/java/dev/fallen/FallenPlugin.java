package dev.fallen;

import dev.fallen.api.FallenAPI;
import dev.fallen.command.FallenCommand;
import dev.fallen.covenant.CovenantBridge;
import dev.fallen.core.DataStore;
import dev.fallen.core.DisguiseHook;
import dev.fallen.core.EssenceService;
import dev.fallen.core.FormManager;
import dev.fallen.core.Milestones;
import dev.fallen.core.Msg;
import dev.fallen.core.NightClock;
import dev.fallen.core.PassiveEffects;
import dev.fallen.core.SigilItem;
import dev.fallen.core.Tuning;
import dev.fallen.core.UnlockService;
import dev.fallen.core.UpgradeService;
import dev.fallen.core.VendorManager;
import dev.fallen.listener.CombatListener;
import dev.fallen.listener.ControlListener;
import dev.fallen.listener.PlayerListener;
import dev.fallen.listener.SigilListener;
import dev.fallen.listener.VendorListener;
import dev.fallen.skill.DummyManager;
import dev.fallen.skill.HotbarManager;
import dev.fallen.form.fiend.MarkManager;
import dev.fallen.skill.SkillManager;
import dev.fallen.form.ghoul.StaggerManager;
import dev.fallen.skill.Targeting;
import dev.fallen.ui.ChoiceUi;
import dev.fallen.ui.UpgradeMenu;
import dev.fallen.ui.VendorShopGui;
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
    private ChoiceUi choiceUi;
    private SigilItem sigils;
    private VendorManager vendors;
    private VendorShopGui vendorShop;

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
        sigils = new SigilItem(this);
        vendors = new VendorManager(this);
        skills = new SkillManager(this);
        hotbar = new HotbarManager(this);
        forms = new FormManager(this);
        menu = new UpgradeMenu(this);
        choiceUi = new ChoiceUi(this);
        vendorShop = new VendorShopGui(this);

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(new PlayerListener(this), this);
        pm.registerEvents(new ControlListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(menu, this);
        pm.registerEvents(new SigilListener(this), this);
        pm.registerEvents(new VendorListener(this), this);
        pm.registerEvents(vendorShop, this);

        Bukkit.getServicesManager().register(FallenAPI.class, api, this, ServicePriority.Normal);
        if (CovenantBridge.present()) CovenantBridge.register(this);
        else getLogger().info("FallenCovenant not found: using world time for night (12000-24000).");
        FallenCommand.register(this);

        forms.start();
        vendors.start();
        warnWanderingVendor();
        skills.start();
        marks.start();
        stagger.start();
        for (Player p : Bukkit.getOnlinePlayers()) forms.onJoin(p); // safe on /reload
    }

    @Override
    public void onDisable() {
        if (skills != null && skills.hollow() != null) skills.hollow().clearAll();
        if (vendors != null) vendors.shutdown();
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
        vendors.refresh(); // the vendor may have been switched on or off, or the mode changed
        warnWanderingVendor();
        return modeChanged;
    }

    /** Wandering vendors are not built yet: say so, so nobody waits for one that will never come. */
    private void warnWanderingVendor() {
        if (!forms.permanent() || !getConfig().getBoolean("vendor.enabled", true)) return;
        String mode = getConfig().getString("vendor.mode", "both");
        if ("wandering".equalsIgnoreCase(mode) || "both".equalsIgnoreCase(mode)) {
            getLogger().warning("vendor.mode is '" + mode + "', but wandering vendors are not implemented yet: "
                    + "only the fixed vendor (/forms vendor set) appears.");
        }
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
    public ChoiceUi choiceUi() { return choiceUi; }
    public SigilItem sigils() { return sigils; }
    public VendorManager vendors() { return vendors; }
    public VendorShopGui vendorShop() { return vendorShop; }
}
