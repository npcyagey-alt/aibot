package dev.aibot.mixin;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Нужен, чтобы подсунуть фейковому соединению "живой" канал (иначе isConnected()/адрес дают NPE). */
@Mixin(Connection.class)
public interface ConnectionAccessor {
    @Accessor("channel")
    void aibot$setChannel(Channel channel);
}
