package net.minecraft.network.syncher;

public final class EntityDataAccessor<T> {
   private int id;
   private final EntityDataSerializer<T> serializer;

   public EntityDataAccessor(final int id, final EntityDataSerializer<T> serializer) {
      this.id = id;
      this.serializer = serializer;
   }

   public int id() {
      return this.id;
   }

   public EntityDataSerializer<T> serializer() {
      return this.serializer;
   }

   // The real id is assigned when the first entity of this class tree is built.
   public void setId(final int id) {
      this.id = id;
   }

   @Override
   public boolean equals(final Object o) {
      if (this == o) {
         return true;
      } else if (o != null && this.getClass() == o.getClass()) {
         EntityDataAccessor<?> that = (EntityDataAccessor<?>)o;
         return this.id == that.id;
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return this.id;
   }

   @Override
   public String toString() {
      return "<entity data: " + this.id + ">";
   }
}
