package net.minecraft.client.gui.screens.packs;

import com.google.common.hash.Hashing;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.StandardOpenOption;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.stream.Stream;
import net.lax1dude.eaglercraft.v1_8.EagRuntime;
import net.lax1dude.eaglercraft.v1_8.internal.FileChooserResult;
import net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.NoticeWithLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackDetector;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.Util;
import net.minecraft.world.level.validation.ContentValidationException;
import org.apache.commons.lang3.mutable.MutableBoolean;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public class PackSelectionScreen extends Screen {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final Component AVAILABLE_TITLE = Component.translatable("pack.available.title");
   private static final Component SELECTED_TITLE = Component.translatable("pack.selected.title");
   private static final Component OPEN_PACK_FOLDER_TITLE = Component.translatable("pack.openFolder");
   private static final Component SEARCH = Component.translatable("gui.packSelection.search").withStyle(EditBox.SEARCH_HINT_STYLE);
   private static final int LIST_WIDTH = 200;
   private static final int HEADER_ELEMENT_SPACING = 4;
   private static final int SEARCH_BOX_HEIGHT = 15;
   private static final Component DRAG_AND_DROP = Component.translatable("pack.dropInfo").withStyle(ChatFormatting.GRAY);
   private static final Component DIRECTORY_BUTTON_TOOLTIP = Component.translatable("pack.folderInfo");
   private static final int RELOAD_COOLDOWN = 20;
   private static final PackSelectionScreen.PackIcon DEFAULT_ICON = new PackSelectionScreen.PackIcon(
      null, Identifier.withDefaultNamespace("textures/misc/unknown_pack.png")
   );
   private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
   private final PackSelectionModel model;
   private PackSelectionScreen.@Nullable Watcher watcher;
   private long ticksToReload;
   private @Nullable TransferableSelectionList availablePackList;
   private @Nullable TransferableSelectionList selectedPackList;
   private @Nullable EditBox search;
   private final Path packDir;
   private @Nullable Button doneButton;
   private final Map<String, PackSelectionScreen.PackIcon> packIcons = new HashMap<>();
   private boolean waitingForPackZip;

   public PackSelectionScreen(final PackRepository repository, final Consumer<PackRepository> output, final Path packDir, final Component title) {
      super(title);
      this.model = new PackSelectionModel(this::populateLists, this::getPackIcon, repository, output);
      this.packDir = packDir;
      // The browser runtime has no WatchService. Without this guard the
      // Resource Packs button throws before the screen is shown.
      try {
         this.watcher = PackSelectionScreen.Watcher.create(packDir);
      } catch (Throwable t) {
         LOGGER.warn("Pack folder watching is not supported here: {}", t.toString());
         this.watcher = null;
      }
   }

   @Override
   public void onClose() {
      this.closePackIcons();
      this.model.commit();
      this.closeWatcher();
   }

   private void closeWatcher() {
      if (this.watcher != null) {
         try {
            this.watcher.close();
            this.watcher = null;
         } catch (Exception var2) {
         }
      }
   }

   @Override
   protected void init() {
      this.layout.setHeaderHeight(4 + 9 + 4 + 9 + 4 + 15 + 4);
      LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(4));
      header.defaultCellSetting().alignHorizontallyCenter();
      header.addChild(new StringWidget(this.getTitle(), this.font));
      header.addChild(new StringWidget(DRAG_AND_DROP, this.font));
      this.search = header.addChild(new EditBox(this.font, 0, 0, 200, 15, SEARCH));
      this.search.setHint(SEARCH);
      this.search.setResponder(this::updateFilteredEntries);
      this.availablePackList = this.layout.addToContents(new TransferableSelectionList(this.minecraft, this, 200, this.height - 66, AVAILABLE_TITLE));
      this.selectedPackList = this.layout.addToContents(new TransferableSelectionList(this.minecraft, this, 200, this.height - 66, SELECTED_TITLE));
      LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
      footer.addChild(
         Button.builder(
               OPEN_PACK_FOLDER_TITLE,
               button -> {
                  if (EaglerHosted.isBrowserRuntime()) {
                     // The browser has no file manager window to open, so the same
                     // button opens the file picker and imports the chosen ZIP pack.
                     this.waitingForPackZip = true;
                     EagRuntime.displayFileChooser("application/zip", "zip");
                  } else {
                     Blaze3D.openPath(this.packDir);
                  }
               }
            )
            .tooltip(Tooltip.create(DIRECTORY_BUTTON_TOOLTIP))
            .build()
      );
      this.doneButton = footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).build());
      this.layout.visitWidgets(x$0 -> this.addRenderableWidget(x$0));
      this.repositionElements();
      this.reload();
   }

   @Override
   protected void setInitialFocus() {
      if (this.search != null) {
         this.setInitialFocus(this.search);
      } else {
         super.setInitialFocus();
      }
   }

   private void updateFilteredEntries(final String value) {
      this.updateFilteredEntries(value, null);
   }

   private void updateFilteredEntries(final String value, final PackSelectionModel.@Nullable EntryBase transferredEntry) {
      this.filterEntries(value, this.model.getSelected(), this.selectedPackList, transferredEntry);
      this.filterEntries(value, this.model.getUnselected(), this.availablePackList, transferredEntry);
   }

   private void filterEntries(
      final String value,
      final Stream<PackSelectionModel.Entry> oldEntries,
      final @Nullable TransferableSelectionList listToUpdate,
      final PackSelectionModel.@Nullable EntryBase transferredEntry
   ) {
      if (listToUpdate != null) {
         String lowerCaseValue = value.toLowerCase(Locale.ROOT);
         Stream<PackSelectionModel.Entry> filteredEntries = oldEntries.filter(
            packEntry -> value.isBlank()
               || packEntry.getId().toLowerCase(Locale.ROOT).contains(lowerCaseValue)
               || packEntry.getTitle().getString().toLowerCase(Locale.ROOT).contains(lowerCaseValue)
               || packEntry.getDescription().getString().toLowerCase(Locale.ROOT).contains(lowerCaseValue)
         );
         listToUpdate.updateList(filteredEntries, transferredEntry);
      }
   }

   @Override
   protected void repositionElements() {
      this.layout.arrangeElements();
      if (this.availablePackList != null) {
         this.availablePackList.updateSizeAndPosition(200, this.layout.getContentHeight(), this.width / 2 - 15 - 200, this.layout.getHeaderHeight());
      }

      if (this.selectedPackList != null) {
         this.selectedPackList.updateSizeAndPosition(200, this.layout.getContentHeight(), this.width / 2 + 15, this.layout.getHeaderHeight());
      }
   }

   @Override
   public void tick() {
      if (this.waitingForPackZip && EagRuntime.fileChooserHasResult()) {
         this.waitingForPackZip = false;
         this.importPackZip(EagRuntime.getFileChooserResult());
      }

      if (this.watcher != null) {
         try {
            if (this.watcher.pollForChanges()) {
               this.ticksToReload = 20L;
            }
         } catch (IOException e) {
            LOGGER.warn("Failed to poll for directory {} changes, stopping", this.packDir);
            this.closeWatcher();
         }
      }

      if (this.ticksToReload > 0L && --this.ticksToReload == 0L) {
         this.reload();
      }
   }

   private void populateLists(final PackSelectionModel.@Nullable EntryBase transferredEntry) {
      if (this.selectedPackList != null) {
         this.selectedPackList.updateList(this.model.getSelected(), transferredEntry);
      }

      if (this.availablePackList != null) {
         this.availablePackList.updateList(this.model.getUnselected(), transferredEntry);
      }

      if (this.search != null) {
         this.updateFilteredEntries(this.search.getValue(), transferredEntry);
      }

      if (this.doneButton != null) {
         this.doneButton.active = !this.selectedPackList.children().isEmpty();
      }
   }

   /**
    * Eagler: copy a browser-chosen resource pack ZIP into the pack folder. The
    * folder source already discovers .zip packs, so the reload below makes the
    * pack selectable and usable without a native file manager.
    */
   private void importPackZip(final @Nullable FileChooserResult result) {
      if (result == null || result.fileName == null) {
         return;
      }
      byte[] data = result.fileData;
      if (data == null || data.length < 4 || data[0] != 'P' || data[1] != 'K') {
         this.packImportFailed(result.fileName);
         return;
      }

      try {
         // TeaVM's ZipInputStream only yields entries on the first read of a
         // buffer, so unpack in one pass and buffer the entries in memory.
         List<String> entryNames = new ArrayList<>();
         List<byte[]> entryDatas = new ArrayList<>();
         long totalBytes = 0L;
         int rootIndex = -1;
         try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
               if (entry.isDirectory()) {
                  continue;
               }
               String name = entry.getName().replace('\\', '/');
               if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                  continue;
               }
               byte[] bytes = PackSelectionScreen.readZipEntry(zip);
               totalBytes += bytes.length;
               if (totalBytes > 128L * 1024L * 1024L) {
                  this.packImportFailed(result.fileName);
                  return;
               }
               if (rootIndex < 0 && "pack.mcmeta".equals(name.substring(name.lastIndexOf('/') + 1))) {
                  rootIndex = entryNames.size();
               }
               entryNames.add(name);
               entryDatas.add(bytes);
            }
         }
         if (entryNames.isEmpty() || rootIndex < 0) {
            this.packImportFailed(result.fileName);
            return;
         }
         String rootName = entryNames.get(rootIndex);
         String root = rootName.length() > "pack.mcmeta".length()
               ? rootName.substring(0, rootName.length() - "pack.mcmeta".length()) : "";

         Files.createDirectories(this.packDir);
         String baseName = PackSelectionScreen.sanitizePackFileName(result.fileName);
         if (baseName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            baseName = baseName.substring(0, baseName.length() - 4);
         }
         String folderName = baseName + "-" + Integer.toHexString(Arrays.hashCode(data));
         // Normalize once: the browser pack dir is relative ("./resourcepacks"),
         // and a normalized target never startsWith that prefix.
         Path destination = this.packDir.resolve(folderName).toAbsolutePath().normalize();
         if (Files.exists(destination)) {
            this.deleteDirectory(destination);
         }
         Files.createDirectories(destination);

         // Eagler: the browser disk cannot open a ZIP as a pack directly, so
         // unpack it into a normal folder pack, like 26.2 did. Files.write() does
         // not reach the IndexedDB store in the browser, but newOutputStream()
         // does (NbtIo saves worlds this way), so stream every entry to disk.
         int written = 0;
         for (int i = 0, l = entryNames.size(); i < l; ++i) {
            String name = entryNames.get(i);
            if (!root.isEmpty()) {
               if (!name.startsWith(root)) {
                  continue;
               }
               name = name.substring(root.length());
            }
            if (name.isEmpty() || name.startsWith("/")) {
               continue;
            }
            Path target = destination.resolve(name).normalize();
            if (!target.startsWith(destination) || name.contains("..")) {
               continue;
            }
            Path parent = target.getParent();
            if (parent != null) {
               Files.createDirectories(parent);
            }
            try (java.io.OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE,
                  StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
               out.write(entryDatas.get(i));
            }
            ++written;
         }
         LOGGER.info("Imported resource pack ZIP {} ({} files) to {}", result.fileName, written, destination);
         if (written == 0 || !Files.isRegularFile(destination.resolve("pack.mcmeta"))) {
            LOGGER.warn("Imported pack is missing pack.mcmeta after unpack: {}", destination);
            this.packImportFailed(result.fileName);
            return;
         }
         this.reload();
      } catch (Exception e) {
         LOGGER.warn("Failed to import resource pack ZIP {}", result.fileName, e);
         this.packImportFailed(result.fileName);
      }
   }

   private void packImportFailed(final String fileName) {
      SystemToast.add(
         this.minecraft.gui.toastManager(),
         SystemToast.SystemToastId.PACK_COPY_FAILURE,
         Component.translatable("pack.copyFailure"),
         Component.literal(fileName)
      );
   }

   private static byte[] readZipEntry(final ZipInputStream zip) throws IOException {
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      byte[] buffer = new byte[16384];
      int count;
      while ((count = zip.read(buffer)) != -1) {
         out.write(buffer, 0, count);
      }
      return out.toByteArray();
   }

   /** Find the folder that holds pack.mcmeta, or null when the ZIP has no pack. */
   private static @Nullable String findZipPackRoot(final byte[] data) throws IOException {
      try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
         ZipEntry entry;
         while ((entry = zip.getNextEntry()) != null) {
            String name = entry.getName().replace('\\', '/');
            int slash = name.lastIndexOf('/');
            String fileName = slash >= 0 ? name.substring(slash + 1) : name;
            if (!entry.isDirectory() && "pack.mcmeta".equals(fileName)) {
               return slash >= 0 ? name.substring(0, slash + 1) : "";
            }
         }
      }
      return null;
   }

   private void deleteDirectory(final Path directory) {
      try (Stream<Path> paths = Files.walk(directory)) {
         paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
            try {
               Files.deleteIfExists(path);
            } catch (IOException ignored) {
            }
         });
      } catch (IOException ignored) {
      }
   }

   private static String sanitizePackFileName(final String fileName) {
      String name = fileName.replace('\\', '/');
      int slash = name.lastIndexOf('/');
      if (slash >= 0) {
         name = name.substring(slash + 1);
      }
      StringBuilder out = new StringBuilder(name.length());
      for (int i = 0; i < name.length(); i++) {
         char c = name.charAt(i);
         out.append((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-' ? c : '_');
      }
      String sanitized = out.toString();
      return sanitized.isEmpty() ? "pack.zip" : sanitized;
   }

   private void reload() {
      this.model.findNewPacks();
      this.populateLists(null);
      this.ticksToReload = 0L;
      this.closePackIcons();
   }

   private void closePackIcons() {
      this.packIcons.values().forEach(icon -> icon.close(this.minecraft.getTextureManager()));
      this.packIcons.clear();
   }

   protected static void copyPacks(final Minecraft minecraft, final List<Path> files, final Path targetDir) {
      MutableBoolean showErrorToast = new MutableBoolean();
      files.forEach(pack -> {
         try (Stream<Path> contents = Files.walk(pack)) {
            contents.forEach(path -> {
               try {
                  Util.copyBetweenDirs(pack.getParent(), targetDir, path);
               } catch (IOException e) {
                  LOGGER.warn("Failed to copy datapack file  from {} to {}", new Object[]{path, targetDir, e});
                  showErrorToast.setTrue();
               }
            });
         } catch (IOException e) {
            LOGGER.warn("Failed to copy datapack file from {} to {}", pack, targetDir);
            showErrorToast.setTrue();
         }
      });
      if (showErrorToast.isTrue()) {
         SystemToast.onPackCopyFailure(minecraft, targetDir.toString());
      }
   }

   @Override
   public void onFilesDrop(final List<Path> files) {
      String names = extractPackNames(files).collect(Collectors.joining(", "));
      this.minecraft
         .gui
         .setScreen(
            new ConfirmScreen(
               result -> {
                  if (result) {
                     List<Path> packCandidates = new ArrayList<>(files.size());
                     Set<Path> leftoverPacks = new HashSet<>(files);
                     PackDetector<Path> packDetector = new PackDetector<Path>(this.minecraft.directoryValidator()) {
                        protected Path createZipPack(final Path content) {
                           return content;
                        }

                        protected Path createDirectoryPack(final Path content) {
                           return content;
                        }
                     };

                     for (Path path : files) {
                        try {
                           Path candidate = packDetector.detectPackResources(path);
                           if (candidate == null) {
                              LOGGER.warn("Path {} does not seem like pack", path);
                           } else {
                              packCandidates.add(candidate);
                              leftoverPacks.remove(candidate);
                           }
                        } catch (ContentValidationException e) {
                           this.minecraft.gui.setScreen(NoticeWithLinkScreen.createPackSymlinkWarningScreen(() -> this.minecraft.gui.setScreen(this)));
                           return;
                        } catch (IOException e) {
                           LOGGER.warn("Failed to check {} for packs", path, e);
                        }
                     }

                     if (!packCandidates.isEmpty()) {
                        copyPacks(this.minecraft, packCandidates, this.packDir);
                        this.reload();
                     }

                     if (!leftoverPacks.isEmpty()) {
                        String leftoverNames = extractPackNames(leftoverPacks).collect(Collectors.joining(", "));
                        this.minecraft
                           .gui
                           .setScreen(
                              new AlertScreen(
                                 () -> this.minecraft.gui.setScreen(this),
                                 Component.translatable("pack.dropRejected.title"),
                                 Component.translatable("pack.dropRejected.message", leftoverNames)
                              )
                           );
                        return;
                     }
                  }

                  this.minecraft.gui.setScreen(this);
               },
               Component.translatable("pack.dropConfirm"),
               Component.literal(names)
            )
         );
   }

   private static Stream<String> extractPackNames(final Collection<Path> files) {
      return files.stream().map(Path::getFileName).map(Path::toString);
   }

   private PackSelectionScreen.PackIcon loadPackIcon(final TextureManager textureManager, final Pack pack) {
      try (PackMetadataResources packResources = pack.openMetadata()) {
         IoSupplier<InputStream> resource = packResources.getRootResource("pack.png");
         if (resource == null) {
            return DEFAULT_ICON;
         }

         String id = pack.getId();
         Identifier location = Identifier.withDefaultNamespace(
            "pack/" + Util.sanitizeName(id, Identifier::validPathChar) + "/" + Hashing.sha1().hashUnencodedChars(id) + "/icon"
         );

         try (
            InputStream stream = resource.get();
            NativeImage iconImage = NativeImage.read(stream);
         ) {
            TextureResources texture = TextureResources.from2dImage(location::toString, iconImage);
            textureManager.registerProvider(location, new ExternalTextureProvider(texture));
            return new PackSelectionScreen.PackIcon(texture, location);
         }
      } catch (Exception e) {
         LOGGER.warn("Failed to load icon from pack {}", pack.getId(), e);
         return DEFAULT_ICON;
      }
   }

   private Identifier getPackIcon(final Pack pack) {
      return this.packIcons.computeIfAbsent(pack.getId(), s -> this.loadPackIcon(this.minecraft.getTextureManager(), pack)).location;
   }

   private record PackIcon(@Nullable TextureResources texture, Identifier location) {
      private void close(final TextureManager textureManager) {
         if (this.texture != null) {
            textureManager.release(this.location);
            this.texture.close();
         }
      }
   }

   private static class Watcher implements AutoCloseable {
      private final WatchService watcher;
      private final Path packPath;

      public Watcher(final Path packPath) throws IOException {
         this.packPath = packPath;
         this.watcher = packPath.getFileSystem().newWatchService();

         try {
            this.watchDir(packPath);

            try (DirectoryStream<Path> paths = Files.newDirectoryStream(packPath)) {
               for (Path path : paths) {
                  if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                     this.watchDir(path);
                  }
               }
            }
         } catch (Exception e) {
            this.watcher.close();
            throw e;
         }
      }

      public static PackSelectionScreen.@Nullable Watcher create(final Path packDir) {
         try {
            return new PackSelectionScreen.Watcher(packDir);
         } catch (IOException e) {
            PackSelectionScreen.LOGGER.warn("Failed to initialize pack directory {} monitoring", packDir, e);
            return null;
         }
      }

      private void watchDir(final Path packPath) throws IOException {
         packPath.register(this.watcher, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY);
      }

      public boolean pollForChanges() throws IOException {
         boolean hasChanges = false;

         WatchKey key;
         while ((key = this.watcher.poll()) != null) {
            for (WatchEvent<?> watchEvent : key.pollEvents()) {
               hasChanges = true;
               if (key.watchable() == this.packPath && watchEvent.kind() == StandardWatchEventKinds.ENTRY_CREATE) {
                  Path newPath = this.packPath.resolve((Path)watchEvent.context());
                  if (Files.isDirectory(newPath, LinkOption.NOFOLLOW_LINKS)) {
                     this.watchDir(newPath);
                  }
               }
            }

            key.reset();
         }

         return hasChanges;
      }

      @Override
      public void close() throws IOException {
         this.watcher.close();
      }
   }
}
