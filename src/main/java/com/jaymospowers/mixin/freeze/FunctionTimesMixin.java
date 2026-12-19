package com.jaymospowers.mixin.freeze;

import com.jaymospowers.core.FunctionTimes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;

/** Times every function the server runs itself ({@link FunctionTimes}). */
@Mixin(ServerFunctionManager.class)
abstract class FunctionTimesMixin {
	@WrapMethod(method = "execute(Lnet/minecraft/commands/functions/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;)V")
	private void jaymospowers$timed(CommandFunction<CommandSourceStack> function, CommandSourceStack source, Operation<Void> original) {
		boolean outer = FunctionTimes.begin();
		long start = outer ? System.nanoTime() : 0L;
		try {
			original.call(function, source);
		} finally {
			FunctionTimes.end(function.id(), outer, start);
		}
	}
}
