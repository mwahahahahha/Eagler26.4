package net.minecraft.resources;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.UnaryOperator;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;

public class ResourceKey<T> {
   public static final Codec<ResourceKey<? extends Registry<?>>> REGISTRY_CODEC = Identifier.CODEC
      .xmap(ResourceKey::createRegistryKey, ResourceKey::identifier);
   public static final StreamCodec<ByteBuf, ResourceKey<? extends Registry<?>>> REGISTRY_STREAM_CODEC = Identifier.STREAM_CODEC
      .map(ResourceKey::createRegistryKey, ResourceKey::identifier);
   // TeaVM wasm-gc cannot allocate Guava weak-value maps: MapMaker's reference
   // queue is null in the browser runtime and computeIfAbsent traps with
   // "dereferencing a null pointer". Strong keys and values are safe here, the
   // set of interned keys is small and bounded by the registries.
   private static final ConcurrentMap<ResourceKey.InternKey, ResourceKey<?>> VALUES = new ConcurrentHashMap<>();
   private final Identifier registryName;
   private final Identifier identifier;

   public static <T> Codec<ResourceKey<T>> codec(final ResourceKey<? extends Registry<T>> registryName) {
      return Identifier.CODEC.xmap(name -> create(registryName, name), ResourceKey::identifier);
   }

   public static <T> StreamCodec<ByteBuf, ResourceKey<T>> streamCodec(final ResourceKey<? extends Registry<T>> registryName) {
      return Identifier.STREAM_CODEC.map(name -> create(registryName, name), ResourceKey::identifier);
   }

   public static <T> ResourceKey<T> create(final ResourceKey<? extends Registry<? extends T>> registryName, final Identifier location) {
      return create(registryName.identifier, location);
   }

   public static <T> ResourceKey<Registry<T>> createRegistryKey(final Identifier root, final Identifier identifier) {
      return create(root, identifier);
   }

   public static <T> ResourceKey<Registry<T>> createRegistryKey(final Identifier identifier) {
      return createRegistryKey(Registries.ROOT_REGISTRY_NAME, identifier);
   }

   private static <T> ResourceKey<T> create(final Identifier registryName, final Identifier identifier) {
      return (ResourceKey<T>)VALUES.computeIfAbsent(new ResourceKey.InternKey(registryName, identifier), k -> new ResourceKey(k.registry, k.identifier));
   }

   private ResourceKey(final Identifier registryName, final Identifier identifier) {
      this.registryName = registryName;
      this.identifier = identifier;
   }

   @Override
   public String toString() {
      return "ResourceKey[" + this.registryName + " / " + this.identifier + "]";
   }

   public boolean isFor(final ResourceKey<? extends Registry<?>> registry) {
      return this.registryName.equals(registry.identifier());
   }

   public <E> Optional<ResourceKey<E>> cast(final ResourceKey<? extends Registry<E>> registry) {
      return this.isFor(registry) ? Optional.of((ResourceKey<E>)this) : Optional.empty();
   }

   public <E> ResourceKey<E> dependent(final ResourceKey<? extends Registry<E>> registryKey, final String suffix) {
      return create(registryKey, this.identifier.withSuffix(suffix));
   }

   public <E> ResourceKey<E> dependent(final ResourceKey<? extends Registry<E>> registryKey, final UnaryOperator<String> decoration) {
      return create(registryKey, this.identifier.withPath(decoration));
   }

   public Identifier identifier() {
      return this.identifier;
   }

   public Identifier registry() {
      return this.registryName;
   }

   public ResourceKey<Registry<T>> registryKey() {
      return createRegistryKey(this.registryName);
   }

   private record InternKey(Identifier registry, Identifier identifier) {
   }
}
