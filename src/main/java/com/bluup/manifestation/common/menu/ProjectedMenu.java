package com.bluup.manifestation.common.menu;

import com.bluup.manifestation.Manifestation;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class ProjectedMenu {

    private static final String TAG_FULL = "projection";
    private static final String TAG_VIEW = "projection_view";
    private static final String TAG_ID = "id";
    private static final String TAG_MENU = "menu";
    private static final String TAG_STATES = "states";
    private static final String TAG_IMAGE = "image";
    private static final int FORMAT = 1;
    private static final StoredIota HIDDEN = new StoredIota(new CompoundTag());

    private final UUID id;
    private final MenuPayload payload;
    @Nullable
    private final CompoundTag image;
    private final MenuEntryState[] states;

    private ProjectedMenu(UUID id, MenuPayload payload, @Nullable CompoundTag image, MenuEntryState[] states) {
        this.id = id;
        this.payload = payload;
        this.image = image;
        this.states = states;
    }

    public static ProjectedMenu create(MenuPayload payload, CompoundTag image) {
        UUID id = UUID.randomUUID();
        MenuPayload stamped = payload.withSessionToken(id);
        return new ProjectedMenu(id, stamped, image.copy(), initialStates(stamped));
    }

    public UUID id() {
        return id;
    }

    public MenuPayload payload() {
        return payload;
    }

    @Nullable
    public CompoundTag image() {
        return image == null ? null : image.copy();
    }

    public int size() {
        return states.length;
    }

    public MenuEntryState state(int index) {
        return states[index];
    }

    public MenuEntryState[] states() {
        return states.clone();
    }

    public void setState(int index, MenuEntryState state) {
        if (index < 0 || index >= states.length) {
            return;
        }
        MenuEntry entry = payload.entries().get(index);
        if (state.kind() == entry.kind()) {
            states[index] = state.sanitizedFor(entry);
        }
    }

    public void save(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putUUID(TAG_ID, id);
        data.putByteArray(TAG_MENU, bytes(buf -> {
            buf.writeVarInt(FORMAT);
            payload.write(buf);
            for (MenuEntry entry : payload.entries()) {
                MenuStateId stateId = entry.stateId();
                buf.writeBoolean(stateId != null);
                if (stateId != null) {
                    stateId.write(buf);
                }
            }
        }));
        data.putByteArray(TAG_STATES, encodeStates(states));
        if (image != null) {
            data.put(TAG_IMAGE, image.copy());
        }
        tag.put(TAG_FULL, data);
    }

    public void saveView(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putUUID(TAG_ID, id);
        data.putByteArray(TAG_MENU, bytes(buf -> {
            buf.writeVarInt(FORMAT);
            view(payload).write(buf);
        }));
        data.putByteArray(TAG_STATES, encodeStates(states));
        tag.put(TAG_VIEW, data);
    }

    @Nullable
    public static ProjectedMenu load(CompoundTag tag) {
        boolean full = tag.contains(TAG_FULL, Tag.TAG_COMPOUND);
        if (!full && !tag.contains(TAG_VIEW, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag data = tag.getCompound(full ? TAG_FULL : TAG_VIEW);
        try {
            UUID id = data.getUUID(TAG_ID);
            MenuPayload payload = readPayload(data.getByteArray(TAG_MENU), full).withSessionToken(id);
            MenuEntryState[] states = decodeStates(data.getByteArray(TAG_STATES), payload);
            CompoundTag image = full ? data.getCompound(TAG_IMAGE).copy() : null;
            return new ProjectedMenu(id, payload, image, states);
        } catch (RuntimeException e) {
            Manifestation.LOGGER.warn("Manifestation: dropping a projected menu that could not be read", e);
            return null;
        }
    }

    public static boolean sameState(MenuEntryState a, MenuEntryState b) {
        return Arrays.equals(bytes(a::write), bytes(b::write));
    }

    private static MenuPayload view(MenuPayload payload) {
        List<MenuEntry> entries = new ArrayList<>(payload.entries().size());
        for (MenuEntry entry : payload.entries()) {
            if (entry.isButton()) {
                entries.add(MenuEntry.button(entry.label(), List.of(), entry.keepOpen()));
            } else if (entry.isSelectList()) {
                entries.add(MenuEntry.selectList(
                    entry.label(),
                    Collections.nCopies(entry.selectOptions().size(), HIDDEN),
                    entry.selectOptionLabels(),
                    entry.selectMaxRows(),
                    entry.selectMulti()
                ));
            } else {
                entries.add(entry.withStateId(null));
            }
        }
        return new MenuPayload(
            payload.title(), entries, payload.layout(), payload.theme(), payload.columns(),
            payload.hand(), payload.dispatchSource(), payload.sessionToken()
        );
    }

    private static MenuPayload readPayload(byte[] bytes, boolean withStateIds) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        int format = buf.readVarInt();
        if (format != FORMAT) {
            throw new IllegalStateException("unknown projected menu format " + format);
        }
        MenuPayload payload = MenuPayload.read(buf);
        if (!withStateIds) {
            return payload;
        }
        List<MenuEntry> entries = new ArrayList<>(payload.entries().size());
        for (MenuEntry entry : payload.entries()) {
            entries.add(buf.readBoolean() ? entry.withStateId(MenuStateId.read(buf)) : entry);
        }
        return new MenuPayload(
            payload.title(), entries, payload.layout(), payload.theme(), payload.columns(),
            payload.hand(), payload.dispatchSource(), payload.sessionToken()
        );
    }

    private static MenuEntryState[] initialStates(MenuPayload payload) {
        List<MenuEntry> entries = payload.entries();
        MenuEntryState[] out = new MenuEntryState[entries.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = MenuEntryState.initial(entries.get(i));
        }
        return out;
    }

    private static byte[] encodeStates(MenuEntryState[] states) {
        return bytes(buf -> {
            buf.writeVarInt(states.length);
            for (MenuEntryState state : states) {
                state.write(buf);
            }
        });
    }

    private static MenuEntryState[] decodeStates(byte[] bytes, MenuPayload payload) {
        MenuEntryState[] out = initialStates(payload);
        if (bytes.length == 0) {
            return out;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        int count = buf.readVarInt();
        if (count != out.length) {
            return out;
        }
        List<MenuEntry> entries = payload.entries();
        for (int i = 0; i < count; i++) {
            MenuEntryState state = MenuEntryState.read(buf);
            if (state.kind() == entries.get(i).kind()) {
                out[i] = state.sanitizedFor(entries.get(i));
            }
        }
        return out;
    }

    private static byte[] bytes(Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writer.accept(buf);
            byte[] out = new byte[buf.readableBytes()];
            buf.readBytes(out);
            return out;
        } finally {
            buf.release();
        }
    }
}
