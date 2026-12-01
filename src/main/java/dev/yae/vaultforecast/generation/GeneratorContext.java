package dev.yae.vaultforecast.generation;

import net.minecraft.core.HolderLookup;

import java.nio.file.Path;

public record GeneratorContext(HolderLookup.Provider registries, Path generatorDirectory) {
}
