package io.github.hazelcaffe.endermcp.mixin;

import com.mojang.authlib.GameProfile;
import io.github.hazelcaffe.endermcp.EnderMcp;
import io.github.hazelcaffe.endermcp.game.ChatLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatListener.class)
abstract class ChatListenerMixin {
    @Inject(method = "handlePlayerChatMessage", at = @At("HEAD"))
    private void endermcp$player(PlayerChatMessage message, GameProfile sender, ChatType.Bound bound, CallbackInfo ci) {
        if (!EnderMcp.isReady() || message.isFullyFiltered() || Minecraft.getInstance().isBlocked(message.sender())) return;
        EnderMcp.get().chat().add(ChatLog.Kind.PLAYER, sender.getName(), bound.decorate(message.decoratedContent()).getString());
    }

    @Inject(method = "handleDisguisedChatMessage", at = @At("HEAD"))
    private void endermcp$disguised(Component message, ChatType.Bound bound, CallbackInfo ci) {
        if (EnderMcp.isReady()) EnderMcp.get().chat().add(ChatLog.Kind.PLAYER, bound.name().getString(), bound.decorate(message).getString());
    }

    @Inject(method = "handleSystemMessage", at = @At("HEAD"))
    private void endermcp$system(Component message, boolean overlay, CallbackInfo ci) {
        if (EnderMcp.isReady()) EnderMcp.get().chat().add(ChatLog.Kind.SYSTEM, null, message.getString());
    }
}
