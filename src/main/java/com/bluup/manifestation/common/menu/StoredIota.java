package com.bluup.manifestation.common.menu;

import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.IotaType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

import java.util.Objects;

public final class StoredIota {
    private final CompoundTag tag;

    public StoredIota(CompoundTag tag) {
        this.tag = Objects.requireNonNull(tag, "tag").copy();
    }

    public static StoredIota of(Iota iota) {
        return new StoredIota(IotaType.serialize(iota));
    }

    public CompoundTag tag() {
        return tag.copy();
    }

    public Iota toIota(ServerLevel world) {
        return IotaType.deserialize(tag.copy(), world);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeNbt(tag);
    }

    public static StoredIota read(FriendlyByteBuf buf) {
        CompoundTag t = buf.readNbt();
        if (t == null) {
            throw new IllegalStateException("StoredIota: received null NBT on wire");
        }
        return new StoredIota(t);
    }

    @Override
    public String toString() {
        return "StoredIota[" + tag + "]";
    }
}
