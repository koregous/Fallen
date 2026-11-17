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

        List<DialogBody> body = new ArrayList<>();
        body.add(DialogBody.plainMessage(Component.text(cfg.getString(first ? "messages.dialog-first" : "messages.dialog-ask", ""))));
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
        buttons.add(button(p, Form.WEREWOLF, "Become a Lycan", NamedTextColor.RED));
        buttons.add(button(p, Form.FIEND, "Become a Fiend", NamedTextColor.DARK_PURPLE));
        buttons.add(button(p, Form.FROSTLING, "Become a Frostling", NamedTextColor.AQUA));
        buttons.add(button(p, Form.WRAITH, "Become a Wraith", NamedTextColor.GRAY));
        buttons.add(button(p, Form.DRAUGR, "Become a Draugr", NamedTextColor.DARK_AQUA));
        buttons.add(button(p, Form.HOLLOW, "Become a Hollow", NamedTextColor.YELLOW));
        buttons.add(button(p, Form.GHOUL, "Become a Ghoul", NamedTextColor.GREEN));
        buttons.add(button(p, Form.HUMAN, "Stay human tonight", NamedTextColor.GRAY));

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

    private ActionButton button(Player p, Form f, String label, NamedTextColor color) {
        boolean locked = f.isMonster() && !plugin.unlocks().owns(plugin.store().get(p), f);
        Component text = Component.text(
                locked ? "Unlock " + f.display() + " (" + plugin.unlocks().cost(f) + " Essence)" : label, color);
        Component tip = Component.text(locked ? "Paid with Essence earned as a form you already have"
                : f.isMonster() ? "Transform until dawn" : "Skip tonight");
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
