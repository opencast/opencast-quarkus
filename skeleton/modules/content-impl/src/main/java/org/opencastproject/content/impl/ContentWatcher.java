package org.opencastproject.content.impl;

import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Calls {@link DirectoryContentSource#refresh()} when something below the directory changes. The watch events are only
 * a trigger; what changed is decided by the snapshot comparison, so lost or duplicate events do no harm. New
 * subdirectories are registered as they appear.
 */
class ContentWatcher implements AutoCloseable {

  private static final Logger logger = Logger.getLogger(ContentWatcher.class);

  private final DirectoryContentSource source;
  private final Duration debounce;
  private final WatchService watchService;
  private final Thread thread;

  ContentWatcher(DirectoryContentSource source, Duration debounce) throws IOException {
    this.source = source;
    this.debounce = debounce;
    this.watchService = FileSystems.getDefault().newWatchService();
    registerTree(source.directory());
    this.thread = new Thread(this::run, "content-watcher-" + source.type());
    this.thread.setDaemon(true);
    this.thread.start();
  }

  private void registerTree(Path root) throws IOException {
    if (!Files.isDirectory(root)) {
      return;
    }
    try (var dirs = Files.walk(root)) {
      for (Path dir : (Iterable<Path>) dirs.filter(Files::isDirectory)::iterator) {
        dir.register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY,
            StandardWatchEventKinds.ENTRY_DELETE);
      }
    }
  }

  private void run() {
    try {
      while (!Thread.currentThread().isInterrupted()) {
        WatchKey key = watchService.take();
        key.pollEvents();
        key.reset();
        // collect the burst of events a single save usually produces
        while ((key = watchService.poll(debounce.toMillis(), TimeUnit.MILLISECONDS)) != null) {
          key.pollEvents();
          key.reset();
        }
        registerTree(source.directory());
        source.refresh();
      }
    } catch (InterruptedException | java.nio.file.ClosedWatchServiceException e) {
      // closing
    } catch (IOException | RuntimeException e) {
      logger.errorf(e, "Watching %s stopped", source.directory());
    }
  }

  @Override
  public void close() throws IOException {
    thread.interrupt();
    watchService.close();
  }
}
