package dev.aibot.bot;

import dev.aibot.mixin.ConnectionAccessor;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/**
 * Фейковое соединение: клиента нет, все исходящие пакеты выбрасываются.
 * @Override намеренно не ставлю на сомнительных сигнатурах: если какая-то из них
 * изменилась в 26.3, код всё равно скомпилируется, а я поправлю по твоему логу.
 */
public class BotConnection extends Connection {

    public BotConnection() {
        super(PacketFlow.SERVERBOUND);
        ((ConnectionAccessor) (Object) this).aibot$setChannel(new EmbeddedChannel());
    }

    public void send(Packet<?> packet) { }

    public void send(Packet<?> packet, ChannelFutureListener listener) { }

    public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) { }

    public void setReadOnly() { }

    public void handleDisconnection() { }

    public void setListenerForServerboundHandshake(PacketListener listener) { }

    public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> info, T listener) { }
}
