package net.minecraft.util;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

public class ClassTreeIdRegistry {
   public static final int NO_ID_VALUE = -1;
   // Key by class name: TeaVM can return a fresh Class wrapper from
   // getSuperclass(), so an identity-keyed map misses the superclass entry and
   // two classes then hand out the same synched data id.
   private final Object2IntMap<String> classToLastIdCache = Util.make(new Object2IntOpenHashMap<String>(), map -> map.defaultReturnValue(-1));

   public int getLastIdFor(final Class<?> clazz) {
      int id = this.classToLastIdCache.getInt(clazz.getName());
      if (id != -1) {
         return id;
      }

      Class<?> superclass = clazz;

      while ((superclass = superclass.getSuperclass()) != null && superclass != Object.class) {
         int newId = this.classToLastIdCache.getInt(superclass.getName());
         if (newId != -1) {
            return newId;
         }
      }

      return -1;
   }

   public int getCount(final Class<?> clazz) {
      return this.getLastIdFor(clazz) + 1;
   }

   public int define(final Class<?> clazz) {
      int id = this.getLastIdFor(clazz);
      int nextId = id == -1 ? 0 : id + 1;
      this.classToLastIdCache.put(clazz.getName(), nextId);
      return nextId;
   }
}
