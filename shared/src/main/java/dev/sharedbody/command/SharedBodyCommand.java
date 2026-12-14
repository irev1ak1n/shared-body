package dev.sharedbody.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.sharedbody.body.BodySession;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.compat.Compat;
import dev.sharedbody.core.Category;
import dev.sharedbody.core.SessionConfig;
import dev.sharedbody.core.SessionModel;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class SharedBodyCommand {
	private SharedBodyCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("sharedbody")
			.then(Commands.literal("create")
				.executes(ctx -> create(ctx, null))
				.then(Commands.argument("name", StringArgumentType.word())
					.executes(ctx -> create(ctx, StringArgumentType.getString(ctx, "name")))))
			.then(Commands.literal("invite")
				.then(Commands.argument("player", EntityArgument.player())
					.executes(SharedBodyCommand::invite)))
			.then(Commands.literal("join")
				.then(Commands.argument("session", StringArgumentType.word())
					.suggests((ctx, b) -> SharedSuggestionProvider.suggest(
						SessionManager.registry().all().stream().map(SessionModel::name).toList(), b))
					.executes(SharedBodyCommand::join)))
			.then(Commands.literal("leave").executes(SharedBodyCommand::leave))
			.then(Commands.literal("start").executes(SharedBodyCommand::start))
			.then(Commands.literal("stop").executes(SharedBodyCommand::stop))
			.then(Commands.literal("shuffle").executes(SharedBodyCommand::shuffle))
			.then(Commands.literal("controls").executes(SharedBodyCommand::controls))
			.then(Commands.literal("timer")
				.then(Commands.literal("off").executes(ctx -> timer(ctx, 0)))
				.then(Commands.argument("minutes", IntegerArgumentType.integer(1, 1440))
					.executes(ctx -> timer(ctx, IntegerArgumentType.getInteger(ctx, "minutes")))))
			.then(Commands.literal("status").executes(SharedBodyCommand::status))
			.then(Commands.literal("help").executes(SharedBodyCommand::help))
			.executes(SharedBodyCommand::help));
	}

	private static boolean privileged(CommandContext<CommandSourceStack> ctx) {
		return Compat.isModerator(ctx.getSource());
	}

	private static int fail(CommandContext<CommandSourceStack> ctx, String message) {
		ctx.getSource().sendFailure(Component.literal(message));
		return 0;
	}

	private static int ok(CommandContext<CommandSourceStack> ctx, String message) {
		ctx.getSource().sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static int create(CommandContext<CommandSourceStack> ctx, String name) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		if (SessionManager.modelOf(p) != null) {
			return fail(ctx, "You are already in a session. Use /sharedbody leave first");
		}
		SessionModel s = SessionManager.create(p, name, dev.sharedbody.ServerConfig.get().newSession());
		return ok(ctx, "Created session '" + s.name() + "'. Invite players with /sharedbody invite <player>, then /sharedbody start");
	}

	private static int invite(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer host = ctx.getSource().getPlayerOrException();
		ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
		String err = SessionManager.invite(host, target);
		if (err != null) {
			return fail(ctx, err);
		}
		SessionModel s = SessionManager.modelOf(host);
		target.sendSystemMessage(Component.literal(host.getGameProfile().name() + " invited you to the shared body session '"
			+ s.name() + "'. Join with /sharedbody join " + s.name()));
		return ok(ctx, "Invited " + target.getGameProfile().name());
	}

	private static int join(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		String err = SessionManager.join(ctx.getSource().getServer(), p, StringArgumentType.getString(ctx, "session"));
		if (err != null) {
			return fail(ctx, err);
		}
		SessionModel s = SessionManager.modelOf(p);
		notifyMembers(ctx, s, p.getGameProfile().name() + " joined the session");
		return ok(ctx, "Joined session '" + s.name() + "'");
	}

	private static int leave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		SessionModel s = SessionManager.modelOf(p);
		if (s == null) {
			return fail(ctx, "You are not in a session");
		}
		SessionManager.leave(ctx.getSource().getServer(), p);
		notifyMembers(ctx, s, p.getGameProfile().name() + " left the session");
		return ok(ctx, "You left the session");
	}

	private static int start(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		String err = SessionManager.start(ctx.getSource().getServer(), p, privileged(ctx));
		return err != null ? fail(ctx, err) : ok(ctx, "The shared body is alive");
	}

	private static int stop(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		String err = SessionManager.stop(ctx.getSource().getServer(), p, privileged(ctx));
		return err != null ? fail(ctx, err) : ok(ctx, "Session stopped");
	}

	private static int shuffle(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		String err = SessionManager.shuffle(p, privileged(ctx));
		return err != null ? fail(ctx, err) : 1;
	}

	private static int timer(CommandContext<CommandSourceStack> ctx, int minutes) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		String err = SessionManager.setTimer(p, minutes, privileged(ctx));
		if (err != null) {
			return fail(ctx, err);
		}
		return ok(ctx, minutes == 0 ? "Automatic shuffle is off" : "Controls will shuffle every " + minutes + " minute(s)");
	}

	private static int controls(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		SessionModel s = SessionManager.modelOf(p);
		if (s == null) {
			return fail(ctx, "You are not in a session");
		}
		if (s.assignment() == null) {
			return fail(ctx, "The session has not started yet");
		}
		StringBuilder sb = new StringBuilder();
		for (UUID id : s.participants()) {
			ServerPlayer m = ctx.getSource().getServer().getPlayerList().getPlayer(id);
			String name = m == null ? "(offline)" : m.getGameProfile().name();
			sb.append(id.equals(p.getUUID()) ? "You" : name).append(": ");
			sb.append(String.join(", ", s.assignment().categoriesOf(id).stream().map(BodySession::label).toList())).append('\n');
		}
		return ok(ctx, sb.toString().stripTrailing());
	}

	private static int status(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		SessionModel s = SessionManager.modelOf(p);
		if (s == null) {
			List<SessionModel> all = SessionManager.registry().all();
			return ok(ctx, "You are not in a session. Open sessions: "
				+ (all.isEmpty() ? "none" : String.join(", ", all.stream().map(SessionModel::name).toList())));
		}
		String timer = !s.timer().enabled() ? "off" : (s.timer().remainingTicks() / 20) + "s until the next shuffle";
		return ok(ctx, "Session '" + s.name() + "': " + s.state().name().toLowerCase() + ", " + s.size() + " player(s), shuffle "
			+ timer + ", host " + name(ctx, s.host()));
	}

	private static String name(CommandContext<CommandSourceStack> ctx, UUID id) {
		ServerPlayer m = ctx.getSource().getServer().getPlayerList().getPlayer(id);
		return m == null ? "(offline)" : m.getGameProfile().name();
	}

	private static int help(CommandContext<CommandSourceStack> ctx) {
		return ok(ctx, """
			/sharedbody create [name] - start a new session
			/sharedbody invite <player> - invite a player (host)
			/sharedbody join <session> - join a session you were invited to
			/sharedbody leave - leave your session
			/sharedbody start - start sharing one body (host, 2-7 players)
			/sharedbody stop - end the session (host)
			/sharedbody shuffle - redistribute the controls now (host)
			/sharedbody controls - who controls what
			/sharedbody timer <minutes>|off - set the automatic shuffle (host)
			/sharedbody status - session info""");
	}

	private static void notifyMembers(CommandContext<CommandSourceStack> ctx, SessionModel s, String text) {
		for (UUID id : s.participants()) {
			ServerPlayer m = ctx.getSource().getServer().getPlayerList().getPlayer(id);
			if (m != null) {
				m.sendSystemMessage(Component.literal(text));
			}
		}
	}
}
