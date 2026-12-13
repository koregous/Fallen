package koregous.fallen.api;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import org.bukkit.entity.Player;

/** Public API. Obtain with Bukkit.getServicesManager().load(FallenAPI.class). */
public final class FallenAPI {
    private final FallenPlugin plugin;
    private volatile BannerZoneProvider banner;
    private volatile RestrictionProvider restriction;
    private volatile AllyProvider allies;

    public FallenAPI(FallenPlugin plugin) { this.plugin = plugin; }

    public Form getActiveForm(Player p) {
        Session s = plugin.forms().peek(p);
        return s != null && s.effectsApplied ? s.form : Form.HUMAN;
    }

    public boolean isTransformed(Player p) { return getActiveForm(p).isMonster(); }

    public int getEssence(Player p, Form f) { return plugin.store().get(p).essence(f); }

    /** Awards Essence to the player's active monster form (no-op if not transformed). */
    public void awardEssence(Player p, int amount, String reason) { plugin.essence().award(p, amount, reason); }

    public void setBannerZoneProvider(BannerZoneProvider p) { this.banner = p; }
    public void setRestrictionProvider(RestrictionProvider p) { this.restriction = p; }
    public void setAllyProvider(AllyProvider p) { this.allies = p; }
    public AllyProvider allies() { return allies; }
    public BannerZoneProvider bannerZones() { return banner; }
    public RestrictionProvider restrictions() { return restriction; }
}
