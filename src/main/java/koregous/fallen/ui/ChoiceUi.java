package koregous.fallen.ui;

import koregous.fallen.config.Msg;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;

/**
 * Dusk form choice. Tries the Paper Dialog API (DialogChoiceUi, loaded by reflection so it can be
 * deleted if it does not compile on your Paper build) and falls back to clickable chat buttons.
 */
public final class ChoiceUi {
    public interface View {
        void show(Player p, boolean first);
    }

    private final FallenPlugin plugin;
    private View dialog;

    public ChoiceUi(FallenPlugin plugin) {
        this.plugin = plugin;
        if (plugin.getConfig().getBoolean("ui.use-dialog", true)) {
            try {
                Class<?> c = Class.forName("koregous.fallen.ui.DialogChoiceUi");
                dialog = (View) c.getConstructor(FallenPlugin.class).newInstance(plugin);
            } catch (Throwable t) {
                plugin.getLogger().info("Dialog UI unavailable, using chat buttons (" + t.getClass().getSimpleName() + ").");
            }
        }
    }

    public void show(Player p, boolean first) {
        if (dialog != null) {
            try {
                dialog.show(p, first);
                return; // the chat buttons are only the fallback for when the dialog fails to open
            } catch (Throwable t) {
                plugin.getLogger().warning("Dialog failed, falling back to chat: " + t);
                dialog = null;
            }
        }
        chat(p, first);
    }

    private void chat(Player p, boolean first) {
        MiniMessage mm = MiniMessage.miniMessage();
        p.sendMessage(mm.deserialize(plugin.getConfig().getString("messages.welcome-title", "")));
        if (plugin.forms().permanent()) {
            p.sendMessage(plugin.msg().raw("dialog-first-perm")); // one-argument lookup: falls back to the built-in text
        } else {
            p.sendMessage(mm.deserialize(plugin.getConfig().getString(first ? "messages.dialog-first" : "messages.dialog-ask", "")));
        }
        PlayerData d = plugin.store().get(p);
        for (Form f : Form.monsters()) {
            Component line = mm.deserialize(plugin.getConfig().getString("messages.dialog-" + f.id(), "")).color(f.color());
            if (!plugin.unlocks().available(d, f)) {
                line = line.append(plugin.msg().raw("locked-suffix", Msg.n("cost", plugin.unlocks().cost(f))));
            }
            p.sendMessage(line);
        }
        if (first) p.sendMessage(mm.deserialize("<gray>" + plugin.getConfig().getString("messages.dialog-controls", "") + "</gray>"));
        if (plugin.forms().permanent()) {
            for (Form f : Form.monsters()) { // the roster is shown in full; locked forms are unlocked in /forms
                if (!plugin.unlocks().available(d, f)) {
                    p.sendMessage(plugin.msg().raw("dialog-locked-hint"));
                    break;
                }
            }
        }
        p.sendMessage(chatButtons(p));
    }

    /**
     * One button per form: switch if the player has it, otherwise unlock (with the price). In permanent mode only
     * the forms the player owns are offered (unlocking moves to the Forms screen) and there is no "stay human" button.
     */
    public Component chatButtons(Player p) {
        var fm = plugin.forms();
        PlayerData d = plugin.store().get(p);
        Component out = Component.empty();
        if (fm.permanent()) {
            for (Form f : Form.monsters()) {
                if (!plugin.unlocks().available(d, f)) continue;
                out = out.append(fm.button("btn-switch", "/forms choose " + f.id(), Msg.form(f))).append(Component.text("  "));
            }
            return out;
        }
        for (Form f : Form.monsters()) {
            out = out.append(plugin.unlocks().owns(d, f)
                    ? fm.button("btn-switch", "/forms choose " + f.id(), Msg.form(f))
                    : fm.button("btn-unlock", "/forms unlock " + f.id(), Msg.form(f), Msg.n("cost", plugin.unlocks().cost(f))));
            out = out.append(Component.text("  "));
        }
        return out.append(fm.button("btn-human", "/forms choose human"));
    }
}
