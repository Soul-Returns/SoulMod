package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.suggestion.Suggestions;
import com.soulreturns.features.profileviewer.SpvCommand;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
//? if >=26.4 {
/*import net.minecraft.commands.SuggestionBox;
*///?} else {
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
//?}

import java.util.concurrent.CompletableFuture;

@Mixin(CommandSuggestions.class)
public abstract class ProfileViewerSuggestionsMixin {
    @Shadow @Final private EditBox input;
    //? if >=26.4 {
    /*@Shadow private SuggestionBox.Result currentParse;

    // 26.4 parses and completes through the connection's SuggestionBox.
    @ModifyExpressionValue(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;commandSuggestions()Lnet/minecraft/commands/SuggestionBox;"))
    private SuggestionBox soul$profileBox(SuggestionBox original) {
        SuggestionBox selected = SpvCommand.suggestionBox(original, input.getValue());
        if (currentParse != null && SpvCommand.fromPvTree(currentParse.parseResults()) != (selected != original)) currentParse = null;
        return selected;
    }

    @WrapOperation(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/SuggestionBox$Result;computeSuggestions(I)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Suggestions> soul$profileRootSuggestion(SuggestionBox.Result parse, int cursor, Operation<CompletableFuture<Suggestions>> original) {
        return SpvCommand.completePvRoot(original.call(parse, cursor), parse.parseResults(), cursor);
    }
    *///?} else {
    @Shadow private ParseResults<ClientSuggestionProvider> currentParse;

    @ModifyExpressionValue(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getCommands()Lcom/mojang/brigadier/CommandDispatcher;"))
    private CommandDispatcher<ClientSuggestionProvider> soul$profileDispatcher(CommandDispatcher<ClientSuggestionProvider> original) {
        CommandDispatcher<ClientSuggestionProvider> selected = SpvCommand.suggestionDispatcher(original, input.getValue());
        if (currentParse != null && currentParse.getContext().getRootNode() != selected.getRoot()) currentParse = null;
        return selected;
    }

    @WrapOperation(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/CommandDispatcher;getCompletionSuggestions(Lcom/mojang/brigadier/ParseResults;I)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Suggestions> soul$profileRootSuggestion(CommandDispatcher<ClientSuggestionProvider> dispatcher, ParseResults<ClientSuggestionProvider> parse, int cursor, Operation<CompletableFuture<Suggestions>> original) {
        return SpvCommand.completePvRoot(original.call(dispatcher, parse, cursor), parse, cursor);
    }
    //?}
}
