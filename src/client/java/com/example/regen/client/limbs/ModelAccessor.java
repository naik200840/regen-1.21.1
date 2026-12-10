package com.example.regen.client.limbs;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Model.class)
public interface ModelAccessor {
    @Accessor("root")
    ModelPart regen$getRoot();
}
