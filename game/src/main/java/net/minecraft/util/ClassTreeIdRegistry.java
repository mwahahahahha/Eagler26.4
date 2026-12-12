package net.minecraft.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;

public class ClassTreeIdRegistry {
   public static final int NO_ID_VALUE = -1;
   // Accessors are grouped by declaring class. The final ids are assigned when the
   // first entity of a class tree is built, after every class in the tree has run
   // its static initializer. TeaVM wasm-gc can run a subclass initializer before
   // its parent, so assigning ids while classes load gives two classes id 0.
   private final Map<String, List<EntityDataAccessor<?>>> classToAccessors = new HashMap<>();

   public <T> EntityDataAccessor<T> define(final Class<?> clazz, final EntityDataSerializer<T> type) {
      EntityDataAccessor<T> accessor = type.createAccessor(NO_ID_VALUE);
      this.classToAccessors.computeIfAbsent(clazz.getName(), name -> new ArrayList<>()).add(accessor);
      return accessor;
   }

   public int resolve(final Class<?> clazz) {
      List<Class<?>> hierarchy = new ArrayList<>();

      for (Class<?> current = clazz; current != null && current != Object.class; current = current.getSuperclass()) {
         hierarchy.add(current);
      }

      int nextId = 0;

      for (int i = hierarchy.size() - 1; i >= 0; i--) {
         List<EntityDataAccessor<?>> accessors = this.classToAccessors.get(hierarchy.get(i).getName());
         if (accessors == null) {
            continue;
         }

         for (EntityDataAccessor<?> accessor : accessors) {
            if (accessor.id() == NO_ID_VALUE) {
               if (nextId > 254) {
                  throw new IllegalArgumentException("Data value id is too big with " + nextId + "! (Max is 254)");
               }

               accessor.setId(nextId);
            }

            nextId = accessor.id() + 1;
         }
      }

      return nextId;
   }
}
