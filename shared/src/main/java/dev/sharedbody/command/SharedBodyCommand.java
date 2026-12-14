package dev.sharedbody.command;

import com.mojang.brigadier.CommandDispatcher;
import dev.sharedbody.body.BodySession;
import dev.sharedbody.body.SessionManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class SharedBodyCommand {
	private SharedBodyCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("sharedbody")
			.then(Commands.literal("poc")
				.then(Commands.argument("mover", EntityArgument.player())
					.then(Commands.argument("looker", EntityArgument.player())
						.executes(ctx -> {
							ServerPlayer mover = EntityArgument.getPlayer(ctx, "mover");
							ServerPlayer looker = EntityArgument.getPlayer(ctx, "looker");
							if (mover == looker) {
								ctx.getSource().sendFailure(Component.literal("Pick two different players"));
								return 0;
							}
							if (SessionManager.of(mover) != null || SessionManager.of(looker) != null) {
								ctx.getSource().sendFailure(Component.literal("Already in a session"));
								return 0;
							}
							SessionManager.startPoc(ctx.getSource().getServer(), mover, looker);
							ctx.getSource().sendSuccess(() -> Component.literal("Shared body started"), true);
							return 1;
						}))))
			.then(Commands.literal("stop")
				.executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					BodySession s = SessionManager.of(p);
					if (s == null) {
						ctx.getSource().sendFailure(Component.literal("You are not in a session"));
						return 0;
					}
					SessionManager.stop(ctx.getSource().getServer(), s);
					return 1;
				})));
	}
}
