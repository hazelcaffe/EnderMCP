package io.github.hazelcaffle.mcmcp.mixin;

import com.mojang.authlib.GameProfile;
import io.github.hazelcaffle.mcmcp.McMcp;
import io.github.hazelcaffle.mcmcp.game.ChatLog;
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
    private void mcmcp$player(PlayerChatMessage message, GameProfile sender, ChatType.Bound bound, CallbackInfo ci) {
        if (!McMcp.isReady() || message.isFullyFiltered() || Minecraft.getInstance().isBlocked(message.sender())) return;
        McMcp.get().chat().add(ChatLog.Kind.PLAYER, sender.getName(), bound.decorate(message.decoratedContent()).getString());
    }

    @Inject(method = "handleDisguisedChatMessage", at = @At("HEAD"))
    private void mcmcp$disguised(Component message, ChatType.Bound bound, CallbackInfo ci) {
        if (McMcp.isReady()) McMcp.get().chat().add(ChatLog.Kind.PLAYER, bound.name().getString(), bound.decorate(message).getString());
    }

    @Inject(method = "handleSystemMessage", at = @At("HEAD"))
    private void mcmcp$system(Component message, boolean overlay, CallbackInfo ci) {
        if (McMcp.isReady()) McMcp.get().chat().add(ChatLog.Kind.SYSTEM, null, message.getString());
    }
}
