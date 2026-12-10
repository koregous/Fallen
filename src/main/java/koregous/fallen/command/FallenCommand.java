package koregous.fallen.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import koregous.fallen.core.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.BiConsumer;

public final class FallenCommand {
    private final FallenPlugin plugin;

    private FallenCommand(FallenPlugin plugin) { this.plugin = plugin; }

    public static void register(FallenPlugin plugin) {
        FallenCommand c = new FallenCommand(plugin);
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(c.build(), "Fallen forms: unlock and change form");
            event.registrar().register(c.skills(), "Fallen skill upgrades");
        });
    }

    private LiteralCommandNode<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("forms")
                .executes(ctx -> {
                    Player p = self(ctx);
                    if (p != null) plugin.formsMenu().open(p);
                    return Command.SINGLE_SUCCESS;
                });

        root.then(Commands.literal("upgrades").executes(ctx -> {
            Player p = self(ctx);
            if (p != null) plugin.menu().open(p);
            return Command.SINGLE_SUCCESS;
        }));

        root.then(Commands.literal("help").executes(ctx -> {
            for (String line : plugin.getConfig().getStringList("messages.tutorial")) {
                ctx.getSource().getSender().sendMessage(MiniMessage.miniMessage().deserialize(line));
            }
            return Command.SINGLE_SUCCESS;
        }));

        root.then(Commands.literal("status").executes(ctx -> {
            Player p = self(ctx);
            if (p == null) return 0;
            PlayerData d = plugin.store().get(p);
            p.sendMessage(Component.text("Form: ", NamedTextColor.GRAY)
                    .append(plugin.forms().isActive(p) ? plugin.forms().peek(p).form.displayName() : Form.HUMAN.displayName()));
            for (Form f : Form.monsters()) {
                StringBuilder sb = new StringBuilder();
                for (Skill s : Skill.forForm(f)) sb.append(s.display()).append(" T").append(d.tier(s)).append("  ");
                String lock = plugin.unlocks().owns(d, f) ? "" : " [locked: " + plugin.unlocks().cost(f) + "]";
                p.sendMessage(f.displayName().append(Component.text(lock + " Essence " + d.essence(f) + " | " + sb, NamedTextColor.GRAY)));
            }
            return Command.SINGLE_SUCCESS;
        }));

        LiteralArgumentBuilder<CommandSourceStack> choose = Commands.literal("choose").executes(ctx -> {
            Player p = self(ctx);
            if (p == null) return 0;
            PlayerData d = plugin.store().get(p);
            if (plugin.forms().permanent()) {
                // permanent mode has no pending night choice: the dialog is for the free first choice, buttons after that
                if (plugin.forms().firstChoicePending(d)) plugin.choiceUi().show(p, true);
                else p.sendMessage(plugin.choiceUi().chatButtons(p));
            } else if (d.nightPending) plugin.choiceUi().show(p, !d.introSeen);
            else p.sendMessage(plugin.choiceUi().chatButtons(p));
            return Command.SINGLE_SUCCESS;
        });
        for (Form f : Form.values()) {
            for (String name : f.commandIds()) { // the id plus any aliases
                choose.then(Commands.literal(name).executes(ctx -> {
                    Player p = self(ctx);
                    if (p != null) plugin.forms().choose(p, f);
                    return Command.SINGLE_SUCCESS;
                }));
            }
        }
        root.then(choose);

        LiteralArgumentBuilder<CommandSourceStack> unlock = Commands.literal("unlock").executes(ctx -> {
            Player p = self(ctx);
            if (p == null) return 0;
            PlayerData d = plugin.store().get(p);
            for (Form f : Form.monsters()) {
                boolean owned = plugin.unlocks().owns(d, f);
                p.sendMessage(f.displayName().append(Component.text(
                        owned ? "  unlocked" : "  " + plugin.unlocks().cost(f) + " Essence",
                        owned ? NamedTextColor.GREEN : NamedTextColor.GRAY)));
            }
            p.sendMessage(plugin.choiceUi().chatButtons(p));
            return Command.SINGLE_SUCCESS;
        });
        for (Form f : Form.monsters()) {
            for (String name : f.commandIds()) {
                unlock.then(Commands.literal(name).executes(ctx -> {
                    Player p = self(ctx);
                    if (p != null) plugin.forms().unlock(p, f);
                    return Command.SINGLE_SUCCESS;
                }));
            }
        }
        root.then(unlock);

        root.then(toggle("ask", "ask-on", "ask-off", (d, v) -> d.alwaysAsk = v));
        root.then(toggle("optout", "optout-on", "optout-off", (d, v) -> d.optOut = v));
        root.then(admin());
        return root.build();
    }

    /** {@code /skills}: the upgrade screen (the old alias of /forms, which now opens the Forms screen). */
    private LiteralCommandNode<CommandSourceStack> skills() {
        return Commands.literal("skills").executes(ctx -> {
            Player p = self(ctx);
            if (p != null) plugin.menu().open(p);
            return Command.SINGLE_SUCCESS;
        }).build();
    }

    private LiteralArgumentBuilder<CommandSourceStack> toggle(String name, String onKey, String offKey,
                                                              BiConsumer<PlayerData, Boolean> setter) {
        return Commands.literal(name)
                .then(Commands.literal("on").executes(ctx -> applyToggle(ctx, true, onKey, offKey, setter)))
                .then(Commands.literal("off").executes(ctx -> applyToggle(ctx, false, onKey, offKey, setter)));
    }

    private int applyToggle(CommandContext<CommandSourceStack> ctx, boolean v, String onKey, String offKey,
                            BiConsumer<PlayerData, Boolean> setter) {
        Player p = self(ctx);
        if (p == null) return 0;
        setter.accept(plugin.store().get(p), v);
        plugin.store().save(p);
        plugin.msg().send(p, v ? onKey : offKey);
        return Command.SINGLE_SUCCESS;
    }

    // ------------------------------------------------------------------ admin

    private LiteralArgumentBuilder<CommandSourceStack> admin() {
        LiteralArgumentBuilder<CommandSourceStack> admin = Commands.literal("admin")
                .requires(src -> src.getSender().hasPermission("fallen.admin"));

        // essence give|set <player> <form id or alias> <amount>
        LiteralArgumentBuilder<CommandSourceStack> essence = Commands.literal("essence");
        for (String mode : new String[]{"give", "set"}) {
            var modeNode = Commands.literal(mode);
            var playerArg = Commands.argument("player", ArgumentTypes.player());
            for (Form f : Form.monsters()) {
                for (String name : f.commandIds()) {
                    playerArg.then(Commands.literal(name)
                            .then(Commands.argument("amount", IntegerArgumentType.integer(0))
                                    .executes(ctx -> {
                                        Player t = target(ctx);
                                        if (t == null) return 0;
                                        int amount = IntegerArgumentType.getInteger(ctx, "amount");
                                        PlayerData d = plugin.store().get(t);
                                        if (mode.equals("give")) d.addEssence(f, amount);
                                        else d.essence.put(f.id(), amount); // always the stored id
                                        plugin.store().save(t);
                                        say(ctx, t.getName() + " now has " + d.essence(f) + " " + f.display() + " Essence.");
                                        return Command.SINGLE_SUCCESS;
                                    })));
                }
            }
            essence.then(modeNode.then(playerArg));
        }
        admin.then(essence);

        admin.then(Commands.literal("reset").then(Commands.argument("player", ArgumentTypes.player()).executes(ctx -> {
            Player t = target(ctx);
            if (t == null) return 0;
            var s = plugin.forms().peek(t);
            plugin.store().get(t); // ensure loaded
            PlayerData fresh = new PlayerData();
            PlayerData d = plugin.store().get(t);
            d.form = fresh.form; d.alwaysAsk = false; d.optOut = false; d.introSeen = false;
            d.essence.clear(); d.tiers.clear(); d.choices.clear(); d.milestones.clear();
            d.lifetimeEssence = 0; d.lifetimeKills = 0;
            if (s != null) for (Skill sk : Skill.values()) s.resetCd(sk);
            plugin.forms().refreshPassives(t);
            plugin.store().save(t);
            plugin.forms().reloadStoredForm(t); // permanent mode: back to human, free first choice again
            say(ctx, "Reset " + t.getName() + ".");
            return Command.SINGLE_SUCCESS;
        })));

        admin.then(Commands.literal("respec").then(Commands.argument("player", ArgumentTypes.player()).executes(ctx -> {
            Player t = target(ctx);
            if (t == null) return 0;
            plugin.upgrades().respec(t);
            say(ctx, "Respecced " + t.getName() + " (Essence refunded).");
            return Command.SINGLE_SUCCESS;
        })));

        var setform = Commands.literal("setform");
        for (Form f : Form.values()) {
            for (String name : f.commandIds()) {
                setform.then(Commands.argument("player", ArgumentTypes.player()).then(Commands.literal(name).executes(ctx -> {
                    Player t = target(ctx);
                    if (t == null) return 0;
                    plugin.forms().force(t, f);
                    say(ctx, t.getName() + " set to " + f.display() + ".");
                    return Command.SINGLE_SUCCESS;
                })));
            }
        }
        admin.then(setform);

        // unlock <player> <form>: grants a form without cost
        var unlockForm = Commands.literal("unlock");
        for (Form f : Form.monsters()) {
            for (String name : f.commandIds()) {
                unlockForm.then(Commands.argument("player", ArgumentTypes.player()).then(Commands.literal(name).executes(ctx -> {
                    Player t = target(ctx);
                    if (t == null) return 0;
                    plugin.unlocks().grant(plugin.store().get(t), f);
                    plugin.store().save(t);
                    say(ctx, t.getName() + " now has " + f.display() + ".");
                    return Command.SINGLE_SUCCESS;
                })));
            }
        }
        admin.then(unlockForm);

        admin.then(Commands.literal("night")
                .then(Commands.literal("on").executes(ctx -> night(ctx, true)))
                .then(Commands.literal("off").executes(ctx -> night(ctx, false))));

        admin.then(Commands.literal("dummy")
                .then(Commands.literal("spawn").executes(ctx -> {
                    Player p = self(ctx);
                    if (p == null) return 0;
                    plugin.dummies().spawn(p.getLocation());
                    say(ctx, "Training dummy spawned.");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("remove").executes(ctx -> {
                    Player p = self(ctx);
                    if (p == null) return 0;
                    say(ctx, "Removed " + plugin.dummies().removeNear(p.getLocation(), 6) + " dummies.");
                    return Command.SINGLE_SUCCESS;
                })));

        // targeting [players|animals] [on|off]: what skills may hit. Edits config.yml in place (comments kept), applies at once.
        var targeting = Commands.literal("targeting").executes(ctx -> {
            say(ctx, "Skill targeting: " + plugin.targeting().summary() + ".");
            say(ctx, "Use /forms admin targeting <players|animals> <on|off>. Hostile mobs are always targets.");
            return Command.SINGLE_SUCCESS;
        });
        for (String key : List.of("players", "animals")) {
            targeting.then(Commands.literal(key)
                    .executes(ctx -> {
                        boolean on = plugin.getConfig().getBoolean("targeting." + key, false);
                        say(ctx, "targeting." + key + " is " + (on ? "ON" : "off") + ".");
                        return Command.SINGLE_SUCCESS;
                    })
                    .then(Commands.literal("on").executes(ctx -> setTargeting(ctx, key, true)))
                    .then(Commands.literal("off").executes(ctx -> setTargeting(ctx, key, false))));
        }
        admin.then(targeting);

        admin.then(Commands.literal("reload").executes(ctx -> {
            boolean modeChanged = plugin.reload();
            say(ctx, "Config reloaded.");
            if (modeChanged) {
                plugin.msg().send(ctx.getSource().getSender(), "mode-changed", Msg.t("mode", plugin.forms().modeName()));
            }
            return Command.SINGLE_SUCCESS;
        }));
        return admin;
    }

    private int setTargeting(CommandContext<CommandSourceStack> ctx, String key, boolean on) {
        boolean kept = koregous.fallen.core.ConfigEdit.setBoolean(plugin, "targeting." + key, on);
        say(ctx, "targeting." + key + " is now " + (on ? "ON" : "off") + ". Applied immediately and saved to config.yml"
                + (kept ? "." : " (comments in config.yml may have been rewritten)."));
        if (on && key.equals("players")) {
            var off = plugin.targeting().pvpOffWorlds();
            if (!off.isEmpty()) {
                say(ctx, "Warning: PvP is off in " + String.join(", ", off) + ". Skills cannot hit players there until world PvP is on.");
            }
            say(ctx, "Allies are never hit: with players on, only same-scoreboard-team players count as allies.");
        }
        if (on && key.equals("animals")) {
            say(ctx, "Tamed pets and mounts are never hit, and minions do not pick animals by themselves.");
        }
        return Command.SINGLE_SUCCESS;
    }

    /**
     * The override moves the reference world's clock and lets the night source (Covenant, or plain world time
     * without it) notice, instead of keeping a second, private idea of night here.
     */
    private int night(CommandContext<CommandSourceStack> ctx, boolean on) {
        org.bukkit.World w = plugin.clock().reference();
        if (w == null) {
            say(ctx, "No reference world.");
            return 0;
        }
        if (plugin.clock().isNight() == on) {
            say(ctx, on ? "It is already night." : "It is already day.");
            return Command.SINGLE_SUCCESS;
        }
        w.setTime(on ? 13000L : 1000L);
        say(ctx, plugin.clock().covenantSource()
                ? "World time set. The night starts or ends once FallenCovenant notices."
                : "World time set. The night starts or ends within a second.");
        return Command.SINGLE_SUCCESS;
    }

    // ------------------------------------------------------------------ helpers

    private Player self(CommandContext<CommandSourceStack> ctx) {
        CommandSender s = ctx.getSource().getSender();
        if (s instanceof Player p) return p;
        s.sendMessage(Component.text("Players only.", NamedTextColor.RED));
        return null;
    }

    private Player target(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        List<Player> list = ctx.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(ctx.getSource());
        if (list.isEmpty()) {
            say(ctx, "No matching player.");
            return null;
        }
        return list.get(0);
    }

    private void say(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().getSender().sendMessage(plugin.msg().raw("prefix").append(Component.text(text, NamedTextColor.GRAY)));
    }
}
