package com.bluup.manifestation.client.menu.execution;

import com.bluup.manifestation.Manifestation;
import com.bluup.manifestation.common.ManifestationNetworking;
import com.bluup.manifestation.common.menu.MenuEntry;
import com.bluup.manifestation.common.menu.MenuEntryState;
import com.bluup.manifestation.common.menu.StoredIota;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MenuActionSender {

    public enum InputKind {
        NULL,
        STRING,
        DOUBLE,
        IOTA_LIST
    }

    public record InputDatum(int order, InputKind kind, String stringValue, double doubleValue, List<StoredIota> iotaValues) {
        public static InputDatum nullValue(int order) {
            return new InputDatum(order, InputKind.NULL, "", 0.0, List.of());
        }

        public static InputDatum string(int order, String value) {
            return new InputDatum(order, InputKind.STRING, value, 0.0, List.of());
        }

        public static InputDatum number(int order, double value) {
            return new InputDatum(order, InputKind.DOUBLE, "", value, List.of());
        }

        public static InputDatum iotaList(int order, List<StoredIota> values) {
            return new InputDatum(order, InputKind.IOTA_LIST, "", 0.0, List.copyOf(values));
        }
    }

    private MenuActionSender() {
    }

    public static void send(
        MenuEntry entry,
        UUID sessionToken,
        List<InputDatum> inputs,
        Map<Integer, MenuEntryState> states
    ) {
        if (!entry.isButton()) {
            Manifestation.LOGGER.debug(
                    "MenuActionSender: entry '{}' is not a button, ignoring send",
                    entry.label().getString());
            return;
        }

        List<StoredIota> actions = entry.actions();
        if (actions.isEmpty()) {
            Manifestation.LOGGER.debug(
                    "MenuActionSender: empty entry '{}', nothing to send",
                    entry.label().getString());
            return;
        }

        Manifestation.LOGGER.debug(
            "MenuActionSender: dispatching entry '{}' ({} iotas)",
            entry.label().getString(), actions.size());

        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUUID(sessionToken);
        buf.writeVarInt(inputs.size());
        for (InputDatum input : inputs) {
            buf.writeVarInt(input.order());
            buf.writeEnum(input.kind());
            if (input.kind() == InputKind.STRING) {
                buf.writeUtf(input.stringValue());
            } else if (input.kind() == InputKind.DOUBLE) {
                buf.writeDouble(input.doubleValue());
            } else {
                buf.writeCollection(input.iotaValues(), (packetBuf, stored) -> stored.write(packetBuf));
            }
        }
        buf.writeCollection(actions, (packetBuf, stored) -> stored.write(packetBuf));

        buf.writeBoolean(entry.keepOpen());
        buf.writeVarInt(states.size());
        for (Map.Entry<Integer, MenuEntryState> state : states.entrySet()) {
            buf.writeVarInt(state.getKey());
            state.getValue().write(buf);
        }

        ClientPlayNetworking.send(
                ManifestationNetworking.DISPATCH_ACTION_C2S,
                buf
        );
    }
}
