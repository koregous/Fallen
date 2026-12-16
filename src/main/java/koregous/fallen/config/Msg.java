package koregous.fallen.config;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;

public final class Msg {
    private final FallenPlugin plugin;
    private final MiniMessage mm = MiniMessage.miniMessage();

    public Msg(FallenPlugin plugin) { this.plugin = plugin; }

    public Component raw(String key, TagResolver... resolvers) {
        String s = plugin.getConfig().getString("messages." + key);
        if (s == null) s = key;
        return mm.deserialize(s, resolvers);
    }

    public Component prefixed(String key, TagResolver... resolvers) {
        return raw("prefix").append(raw(key, resolvers));
    }

    public void send(CommandSender to, String key, TagResolver... resolvers) {
        to.sendMessage(prefixed(key, resolvers));
    }

    public static TagResolver form(Form f) { return Placeholder.component("form", f.displayName()); }
    public static TagResolver n(String name, Number v) { return Placeholder.unparsed(name, String.valueOf(v)); }
    public static TagResolver t(String name, String v) { return Placeholder.unparsed(name, v); }
    public static TagResolver c(String name, Component v) { return Placeholder.component(name, v); }
}
