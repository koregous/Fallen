package dev.fallen.ui;

import dev.fallen.FallenPlugin;
import dev.fallen.core.Msg;
import dev.fallen.model.Form;
import dev.fallen.model.PlayerData;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Paper Dialog API version of the dusk choice. If this file fails to compile on your Paper build,
 * simply delete it: ChoiceUi loads it by reflection and falls back to chat buttons.
 */
@SuppressWarnings("UnstableApiUsage")
public final class DialogChoiceUi implements ChoiceUi.View {
    private final FallenPlugin plugin;

    public DialogChoiceUi(FallenPlugin plugin) { this.plugin = plugin; }

    @Override
    public void show(Player p, boolean first) {
        MiniMessage mm = MiniMessage.miniMessage();
        var cfg = plugin.getConfig();

        boolean perm = plugin.forms().permanent();
        List<DialogBody> body = new ArrayList<>();
        String intro = perm ? cfg.getString("messages.dialog-first-perm") // one-argument lookup: built-in fallback
                : cfg.getString(first ? "messages.dialog-first" : "messages.dialog-ask", "");
        body.add(DialogBody.plainMessage(Component.text(intro == null ? "" : intro)));
        PlayerData data = plugin.store().get(p);
        for (Form f : Form.monsters()) {
            Component line = Component.text(cfg.getString("messages.dialog-" + f.id(), ""), f.color());
            if (!plugin.unlocks().owns(data, f)) {
                line = line.append(plugin.msg().raw("locked-suffix", Msg.n("cost", plugin.unlocks().cost(f))));
            }
            body.add(DialogBody.plainMessage(line));
        }
        if (first) body.add(DialogBody.plainMessage(Component.text(cfg.getString("messages.dialog-controls", ""), NamedTextColor.GRAY)));

        List<ActionButton> buttons = new ArrayList<>();
        addButton(buttons, p, first, perm, Form.WEREWOLF, "Become a Lycan", NamedTextColor.RED);
        addButton(buttons, p, first, perm, Form.FIEND, "Become a Fiend", NamedTextColor.DARK_PURPLE);
        addButton(buttons, p, first, perm, Form.FROSTLING, "Become a Frostling", NamedTextColor.AQUA);
        addButton(buttons, p, first, perm, Form.WRAITH, "Become a Wraith", NamedTextColor.GRAY);
        addButton(buttons, p, first, perm, Form.DRAUGR, "Become a Draugr", NamedTextColor.DARK_AQUA);
        addButton(buttons, p, first, perm, Form.HOLLOW, "Become a Hollow", NamedTextColor.YELLOW);
        addButton(buttons, p, first, perm, Form.GHOUL, "Become a Ghoul", NamedTextColor.GREEN);
        addButton(buttons, p, first, perm, Form.HUMAN, "Stay human tonight", NamedTextColor.GRAY);

        Component title = mm.deserialize(cfg.getString("messages.welcome-title", "Night falls"));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(body)
                        .build())
                .type(DialogType.multiAction(buttons).columns(1).build()));
        p.showDialog(dialog);
    }

    /**
     * Night mode lists every form (locked ones as "Unlock" buttons). Permanent mode lists only forms the player
     * owns, and "Become human" only when this is not the free first choice.
     */
    private void addButton(List<ActionButton> buttons, Player p, boolean first, boolean perm,
                           Form f, String label, NamedTextColor color) {
        if (perm) {
            if (f == Form.HUMAN ? first : !plugin.unlocks().owns(plugin.store().get(p), f)) return;
            if (f == Form.HUMAN) label = "Become human";
        }
        buttons.add(button(p, f, label, color));
    }

    private ActionButton button(Player p, Form f, String label, NamedTextColor color) {
        boolean perm = plugin.forms().permanent();
        boolean locked = !perm && f.isMonster() && !plugin.unlocks().owns(plugin.store().get(p), f);
        Component text = Component.text(
                locked ? "Unlock " + f.display() + " (" + plugin.unlocks().cost(f) + " Essence)" : label, color);
        Component tip;
        if (perm) {
            tip = Component.text(plugin.forms().firstChoicePending(plugin.store().get(p))
                    ? "Your first choice is free"
                    : "Costs one " + f.display() + " Sigil (you hold " + plugin.sigils().count(p, f) + ")");
        } else {
            tip = Component.text(locked ? "Paid with Essence earned as a form you already have"
                    : f.isMonster() ? "Transform until dawn" : "Skip tonight");
        }
        return ActionButton.create(
                text,
                tip,
                220,
                DialogAction.customClick((view, audience) ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!p.isOnline()) return;
                            p.closeDialog();
                            if (locked) plugin.forms().unlock(p, f);
                            else plugin.forms().choose(p, f);
                        }), ClickCallback.Options.builder().build()));
    }
}
