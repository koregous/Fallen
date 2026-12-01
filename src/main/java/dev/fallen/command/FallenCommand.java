package dev.fallen.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.fallen.FallenPlugin;
import dev.fallen.model.Form;
import dev.fallen.model.PlayerData;
import dev.fallen.model.Skill;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import dev.fallen.core.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public final class FallenCommand {
    private final FallenPlugin plugin;

    private FallenCommand(FallenPlugin plugin) { this.plugin = plugin; }

    public static void register(FallenPlugin plugin) {
        FallenCommand c = new FallenCommand(plugin);
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(c.build(), "Fallen forms, skills and upgrades", List.of("skills")));
    }

    private LiteralCommandNode<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("forms")
                .executes(ctx -> {
                    Player p = self(ctx);
                    if (p != null) plugin.menu().open(p);
                    return Command.SINGLE_SUCCESS;
                });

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
            for (String name : f.commandIds()) { // includes aliases such as "lycan"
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
            if (plugin.forms().permanent()) { // forms are bought at the Vendor now
                plugin.msg().send(p, "unlock-at-vendor");
                return Command.SINGLE_SUCCESS;
            }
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
        root.then(vendor());

        root.then(toggle("ask", "ask-on", "ask-off", (d, v) -> d.alwaysAsk = v));
        root.then(toggle("optout", "optout-on", "optout-off", (d, v) -> d.optOut = v));
        root.then(admin());
        return root.build();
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

    // ------------------------------------------------------------------ vendor

    /** {@code /forms vendor} for everyone; the sub-commands need {@code fallen.admin.vendor}. */
    private LiteralArgumentBuilder<CommandSourceStack> vendor() {
        Predicate<CommandSourceStack> admin = src -> src.getSender().hasPermission("fallen.admin.vendor");
        LiteralArgumentBuilder<CommandSourceStack> v = Commands.literal("vendor").executes(ctx -> {
            Player p = self(ctx);
            if (p != null) plugin.vendors().tellWhere(p);
            return Command.SINGLE_SUCCESS;
        });

        v.then(Commands.literal("set").requires(admin).executes(ctx -> {
            Player p = self(ctx);
            if (p == null) return 0;
            plugin.vendors().setFixed(p.getLocation());
            plugin.msg().send(p, "vendor-set");
            return Command.SINGLE_SUCCESS;
        }));

        v.then(Commands.literal("remove").requires(admin).executes(ctx -> {
            if (!plugin.vendors().clearFixed()) {
                say(ctx, "There is no fixed vendor.");
                return 0;
            }
            plugin.msg().send(ctx.getSource().getSender(), "vendor-removed");
            return Command.SINGLE_SUCCESS;
        }));

        v.then(Commands.literal("status").requires(admin).executes(ctx -> {
            for (String line : plugin.vendors().statusLines()) say(ctx, line);
            return Command.SINGLE_SUCCESS;
        }));

        // give <player> <form id or alias> [n]: hands out sigils ("human" is the Sigil of Humanity)
        var give = Commands.literal("give").requires(admin);
        var playerArg = Commands.argument("player", ArgumentTypes.player());
        for (Form f : Form.values()) {
            for (String name : f.commandIds()) {
                playerArg.then(Commands.literal(name)
                        .executes(ctx -> giveSigils(ctx, f, 1))
                        .then(Commands.argument("n", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> giveSigils(ctx, f, IntegerArgumentType.getInteger(ctx, "n")))));
            }
        }
        v.then(give.then(playerArg));
        return v;
    }

    private int giveSigils(CommandContext<CommandSourceStack> ctx, Form f, int n) throws CommandSyntaxException {
        Player t = target(ctx);
        if (t == null) return 0;
        plugin.sigils().give(t, f, n);
        plugin.store().save(t);
        plugin.msg().send(ctx.getSource().getSender(), "vendor-given", Msg.n("n", n), Msg.form(f), Msg.t("player", t.getName()));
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

    /**
     * Night belongs to Adversary, so the override moves the reference world's clock and lets Adversary notice
     * (it checks every 5 seconds), instead of keeping a second, private idea of night here.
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
        say(ctx, "World time set. Adversary starts or ends the night within about 5 seconds.");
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
