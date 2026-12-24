package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** Registers server commands, as NeoForge's RegisterCommandsEvent; posted from Fabric's command callback */
public class RegisterCommandsEvent extends Event {
  private final CommandDispatcher<CommandSourceStack> dispatcher;
  private final Commands.CommandSelection environment;
  private final CommandBuildContext context;

  public RegisterCommandsEvent(CommandDispatcher<CommandSourceStack> dispatcher, Commands.CommandSelection environment, CommandBuildContext context) {
    this.dispatcher = dispatcher;
    this.environment = environment;
    this.context = context;
  }

  public CommandDispatcher<CommandSourceStack> getDispatcher() {
    return dispatcher;
  }

  public Commands.CommandSelection getCommandSelection() {
    return environment;
  }

  public CommandBuildContext getBuildContext() {
    return context;
  }
}
