package com.box.l10n.mojito.cli.command;

import static java.util.Optional.ofNullable;

import com.beust.jcommander.Parameter;
import com.beust.jcommander.Parameters;
import com.box.l10n.mojito.LocaleMappingHelper;
import com.box.l10n.mojito.apiclient.AssetClient;
import com.box.l10n.mojito.apiclient.exception.AssetNotFoundException;
import com.box.l10n.mojito.apiclient.exception.PollableTaskException;
import com.box.l10n.mojito.apiclient.model.AssetAssetSummary;
import com.box.l10n.mojito.apiclient.model.ImportLocalizedAssetBody;
import com.box.l10n.mojito.apiclient.model.LocaleRepository;
import com.box.l10n.mojito.apiclient.model.RepositoryRepository;
import com.box.l10n.mojito.cli.command.param.Param;
import com.box.l10n.mojito.cli.console.ConsoleWriter;
import com.box.l10n.mojito.cli.filefinder.FileMatch;
import com.box.l10n.mojito.cli.filefinder.file.FileType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.fusesource.jansi.Ansi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * @author jaurambault
 */
@Component
@Scope("prototype")
@Parameters(
    commandNames = {"import"},
    commandDescription = "Import localized assets into the TMS")
public class ImportLocalizedAssetCommand extends Command {

  /** logger */
  static Logger logger = LoggerFactory.getLogger(ImportLocalizedAssetCommand.class);

  @Autowired ConsoleWriter consoleWriter;

  @Parameter(
      names = {Param.REPOSITORY_LONG, Param.REPOSITORY_SHORT},
      arity = 1,
      required = true,
      description = Param.REPOSITORY_DESCRIPTION)
  String repositoryParam;

  @Parameter(
      names = {Param.SOURCE_DIRECTORY_LONG, Param.SOURCE_DIRECTORY_SHORT},
      arity = 1,
      required = false,
      description = Param.SOURCE_DIRECTORY_DESCRIPTION)
  String sourceDirectoryParam;

  @Parameter(
      names = {Param.TARGET_DIRECTORY_LONG, Param.TARGET_DIRECTORY_SHORT},
      arity = 1,
      required = false,
      description = Param.TARGET_DIRECTORY_DESCRIPTION)
  String targetDirectoryParam;

  @Parameter(
      names = {Param.REPOSITORY_LOCALES_MAPPING_LONG, Param.REPOSITORY_LOCALES_MAPPING_SHORT},
      arity = 1,
      required = false,
      description = Param.REPOSITORY_LOCALES_MAPPING_DESCRIPTION)
  String localeMappingParam;

  @Parameter(
      names = {Param.FILE_TYPE_LONG, Param.FILE_TYPE_SHORT},
      variableArity = true,
      required = false,
      description = Param.FILE_TYPE_DESCRIPTION,
      converter = FileTypeConverter.class)
  List<FileType> fileTypes;

  @Parameter(
      names = {Param.FILTER_OPTIONS_LONG, Param.FILTER_OPTIONS_SHORT},
      variableArity = true,
      required = false,
      description = Param.FILTER_OPTIONS_DESCRIPTION)
  List<String> filterOptionsParam;

  @Parameter(
      names = {Param.SOURCE_LOCALE_LONG, Param.SOURCE_LOCALE_SHORT},
      arity = 1,
      required = false,
      description = Param.SOURCE_LOCALE_DESCRIPTION)
  String sourceLocale;

  @Parameter(
      names = {Param.SOURCE_REGEX_LONG, Param.SOURCE_REGEX_SHORT},
      arity = 1,
      required = false,
      description = Param.SOURCE_REGEX_DESCRIPTION)
  String sourcePathFilterRegex;

  @Parameter(
      names = {Param.DIR_PATH_INCLUDE_PATTERNS_LONG},
      variableArity = true,
      required = false,
      description = Param.DIR_PATH_INCLUDE_PATTERNS_DESCRIPTION)
  List<String> directoriesIncludePatterns = null;

  @Parameter(
      names = {Param.DIR_PATH_EXCLUDE_PATTERNS_LONG},
      variableArity = true,
      required = false,
      description = Param.DIR_PATH_EXCLUDE_PATTERNS_DESCRIPTION)
  List<String> directoriesExcludePatterns = null;

  @Parameter(
      names = {"--status-equal-target"},
      required = false,
      description =
          "Status of the imported translation when the target is the same as "
              + "the parent (SKIPPED for no import). Applies only to fully translated locales",
      converter = ImportLocalizedAssetBodyStatusForEqualTargetConverter.class)
  ImportLocalizedAssetBody.StatusForEqualTargetEnum statusForEqualTarget =
      ImportLocalizedAssetBody.StatusForEqualTargetEnum.APPROVED;

  /** Maximum number of imports that run at the same time with {@code --parallel}. */
  static final int PARALLEL_THREADS = 10;

  @Parameter(
      names = {"--parallel"},
      required = false,
      description =
          "Import the localized files in parallel (up to "
              + PARALLEL_THREADS
              + " imports at the same time). Parent locales are imported before their child "
              + "locales, so the result is the same as a sequential import.")
  Boolean isParallel = false;

  /** Thread pool size for {@code --parallel}. Not a CLI option, tests can change it. */
  int parallelThreads = PARALLEL_THREADS;

  @Autowired AssetClient assetClient;

  @Autowired CommandHelper commandHelper;

  @Autowired LocaleMappingHelper localeMappingHelper;

  RepositoryRepository repository;

  CommandDirectories commandDirectories;

  /** Contains a map of locale for generating localized file a locales defined in the repository. */
  Map<String, String> inverseLocaleMapping;

  @Override
  public void execute() throws CommandException {

    consoleWriter
        .newLine()
        .a("Start importing localized files for repository: ")
        .fg(Ansi.Color.CYAN)
        .a(repositoryParam)
        .println(2);

    repository = commandHelper.findRepositoryByName(repositoryParam);
    commandDirectories = new CommandDirectories(sourceDirectoryParam, targetDirectoryParam);
    inverseLocaleMapping = localeMappingHelper.getInverseLocaleMapping(localeMappingParam);

    List<FileMatch> sourceFileMatches =
        commandHelper.getSourceFileMatches(
            commandDirectories,
            fileTypes,
            sourceLocale,
            sourcePathFilterRegex,
            directoriesIncludePatterns,
            directoriesExcludePatterns);

    if (isParallel) {
      importInParallel(sourceFileMatches);
    } else {
      for (FileMatch sourceFileMatch : sourceFileMatches) {
        for (LocaleRepository locale : getLocalesForImport()) {
          doImportFileMatch(sourceFileMatch, locale);
        }
      }
    }

    consoleWriter.fg(Ansi.Color.GREEN).newLine().a("Finished").println(2);
  }

  protected void doImportFileMatch(FileMatch fileMatch, LocaleRepository locale)
      throws CommandException {
    logger.info("Importing for locale: {}", locale.getBcp47Tag());
    Path targetPath = getTargetPath(fileMatch, locale);

    consoleWriter
        .a(" - Importing file: ")
        .fg(Ansi.Color.MAGENTA)
        .a(targetPath.toString())
        .println();

    ImportLocalizedAssetBody importLocalizedAssetForContent =
        sendImportRequest(fileMatch, targetPath, getAssetId(fileMatch), locale);

    try {
      commandHelper.waitForPollableTask(importLocalizedAssetForContent.getPollableTask().getId());
    } catch (PollableTaskException e) {
      throw new CommandException(e.getMessage(), e.getCause());
    }
  }

  Long getAssetId(FileMatch fileMatch) throws CommandException {
    try {
      AssetAssetSummary assetByPathAndRepositoryId =
          assetClient.getAssetByPathAndRepositoryId(fileMatch.getSourcePath(), repository.getId());
      return assetByPathAndRepositoryId.getId();
    } catch (AssetNotFoundException ex) {
      throw new CommandException(
          "No asset for file [" + fileMatch.getPath() + "] into repo [" + repositoryParam + "]",
          ex);
    }
  }

  /**
   * Sends the content of a localized file to the server. The server imports it asynchronously, use
   * the returned pollable task to wait for the import to finish.
   *
   * <p>Used by the sequential and the parallel imports, so that both send the same requests.
   */
  ImportLocalizedAssetBody sendImportRequest(
      FileMatch fileMatch, Path targetPath, Long assetId, LocaleRepository locale) {
    ImportLocalizedAssetBody importLocalizedAssetBody = new ImportLocalizedAssetBody();
    importLocalizedAssetBody.setContent(commandHelper.getFileContent(targetPath));
    importLocalizedAssetBody.setStatusForEqualTarget(statusForEqualTarget);
    importLocalizedAssetBody.setFilterConfigIdOverride(
        ofNullable(fileMatch.getFileType().getFilterConfigIdOverride())
            .map(
                filterConfigIdOverride ->
                    ImportLocalizedAssetBody.FilterConfigIdOverrideEnum.fromValue(
                        filterConfigIdOverride.name()))
            .orElse(null));
    importLocalizedAssetBody.setFilterOptions(
        commandHelper.getFilterOptionsOrDefaults(fileMatch.getFileType(), filterOptionsParam));
    return assetClient.importLocalizedAsset(importLocalizedAssetBody, assetId, locale.getId());
  }

  /**
   * Imports the localized files with a fixed thread pool.
   *
   * <p>The import of a child locale compares the translations with the current translations of its
   * parent locale. To get the same result as the sequential import (that imports parent locales
   * first), the locales are imported level by level (see {@link ImportLocaleLevels}): all the
   * imports of a level must finish before the next level starts. Files have no ordering constraint:
   * the import of a file only uses the text units of its own asset.
   */
  void importInParallel(List<FileMatch> sourceFileMatches) throws CommandException {
    List<List<LocaleRepository>> localeLevels =
        ImportLocaleLevels.group(repository.getRepositoryLocales(), getLocalesForImport());

    List<List<ImportTask>> importTasksByLevel =
        getImportTasksByLevel(sourceFileMatches, localeLevels);

    int numberOfImports = importTasksByLevel.stream().mapToInt(List::size).sum();
    printParallelImportStart(sourceFileMatches.size(), numberOfImports, localeLevels.size());

    ExecutorService executorService = Executors.newFixedThreadPool(parallelThreads);
    try {
      for (int level = 0; level < importTasksByLevel.size(); level++) {
        List<ImportTask> importTasks = importTasksByLevel.get(level);
        printLevelStart(level + 1, importTasksByLevel.size(), importTasks.size());
        runImportTasks(executorService, importTasks);
      }
    } finally {
      executorService.shutdownNow();
    }
  }

  /**
   * Prepares all the imports before starting any of them: it looks up each asset once (instead of
   * once per locale) and checks that the localized files exist. If an asset or a file is missing,
   * the command stops before it imports anything.
   */
  List<List<ImportTask>> getImportTasksByLevel(
      List<FileMatch> sourceFileMatches, List<List<LocaleRepository>> localeLevels)
      throws CommandException {

    List<List<ImportTask>> importTasksByLevel = new ArrayList<>();
    for (int level = 0; level < localeLevels.size(); level++) {
      importTasksByLevel.add(new ArrayList<>());
    }

    for (FileMatch sourceFileMatch : sourceFileMatches) {
      Long assetId = getAssetId(sourceFileMatch);

      for (int level = 0; level < localeLevels.size(); level++) {
        for (LocaleRepository locale : localeLevels.get(level)) {
          Path targetPath = getTargetPath(sourceFileMatch, locale);
          if (!Files.exists(targetPath)) {
            throw new CommandException(
                "Localized file not found: [" + targetPath + "], nothing was imported");
          }
          importTasksByLevel
              .get(level)
              .add(new ImportTask(sourceFileMatch, assetId, locale, targetPath));
        }
      }
    }

    return importTasksByLevel;
  }

  /**
   * Runs the imports of one level and waits for all of them to finish.
   *
   * <p>If an import fails, the imports of the level that have not started yet are skipped, the
   * imports that are running finish (the server jobs can't be cancelled), and then the command
   * stops with all the errors. It is safe to run the command again: the server doesn't change the
   * translations that are already imported.
   */
  void runImportTasks(ExecutorService executorService, List<ImportTask> importTasks)
      throws CommandException {

    AtomicBoolean failed = new AtomicBoolean(false);

    List<Future<Boolean>> futures = new ArrayList<>();
    for (ImportTask importTask : importTasks) {
      futures.add(executorService.submit(() -> runImportTask(importTask, failed)));
    }

    List<String> errors = new ArrayList<>();
    int skipped = 0;

    for (int i = 0; i < futures.size(); i++) {
      try {
        if (!futures.get(i).get()) {
          skipped++;
        }
      } catch (ExecutionException e) {
        ImportTask importTask = importTasks.get(i);
        errors.add(
            importTask.locale().getBcp47Tag()
                + " ["
                + importTask.targetPath()
                + "]: "
                + e.getCause().getMessage());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new CommandException("Interrupted while waiting for the imports to finish", e);
      }
    }

    if (!errors.isEmpty()) {
      throw new CommandException(
          errors.size()
              + " import(s) failed, "
              + skipped
              + " import(s) of the same level were skipped and the next levels were not started:\n"
              + String.join("\n", errors));
    }
  }

  /**
   * Imports one localized file for one locale, in a thread of the pool.
   *
   * @return {@code true} if the file was imported, {@code false} if it was skipped because another
   *     import of the level failed
   */
  boolean runImportTask(ImportTask importTask, AtomicBoolean failed) {
    if (failed.get()) {
      return false;
    }

    try {
      ImportLocalizedAssetBody importLocalizedAssetForContent =
          sendImportRequest(
              importTask.fileMatch(),
              importTask.targetPath(),
              importTask.assetId(),
              importTask.locale());

      // The default wait redraws the console lines: it can't be used by many threads at once
      commandHelper.waitForPollableTaskSilencedOutput(
          importLocalizedAssetForContent.getPollableTask().getId());

      printImported(importTask);
      return true;
    } catch (RuntimeException e) {
      failed.set(true);
      throw e;
    }
  }

  // The console writer is not thread-safe: all the parallel output goes through synchronized
  // methods

  synchronized void printParallelImportStart(
      int numberOfFiles, int numberOfImports, int numberOfLevels) {
    consoleWriter
        .a("Importing in parallel: ")
        .fg(Ansi.Color.CYAN)
        .a(numberOfImports)
        .reset()
        .a(" imports (" + numberOfFiles + " file(s)) with ")
        .a(parallelThreads)
        .a(" threads, in ")
        .a(numberOfLevels)
        .a(" locale level(s)")
        .println();
  }

  synchronized void printLevelStart(int level, int numberOfLevels, int numberOfImports) {
    consoleWriter
        .newLine()
        .a("Locale level ")
        .a(level)
        .a("/")
        .a(numberOfLevels)
        .a(": ")
        .a(numberOfImports)
        .a(" imports")
        .println();
  }

  synchronized void printImported(ImportTask importTask) {
    consoleWriter
        .a(" - Imported ")
        .fg(Ansi.Color.YELLOW)
        .a(importTask.locale().getBcp47Tag())
        .reset()
        .a(": ")
        .fg(Ansi.Color.MAGENTA)
        .a(importTask.targetPath().toString())
        .println();
  }

  /** One import: one localized file for one locale. */
  record ImportTask(FileMatch fileMatch, Long assetId, LocaleRepository locale, Path targetPath) {}

  public Collection<LocaleRepository> getLocalesForImport() {
    Collection<LocaleRepository> sortedRepositoryLocales =
        commandHelper.getSortedRepositoryLocales(repository).values();
    filterLocalesWithMapping(sortedRepositoryLocales);
    return sortedRepositoryLocales;
  }

  private void filterLocalesWithMapping(Collection<LocaleRepository> locales) {

    if (inverseLocaleMapping != null) {
      Iterator<LocaleRepository> iterator = locales.iterator();
      while (iterator.hasNext()) {
        LocaleRepository l = iterator.next();
        if (!inverseLocaleMapping.containsKey(l.getBcp47Tag())) {
          iterator.remove();
        }
      }
    }
  }

  private Path getTargetPath(FileMatch fileMatch, LocaleRepository locale) throws CommandException {

    String targetLocale;

    if (inverseLocaleMapping != null) {
      targetLocale = inverseLocaleMapping.get(locale.getBcp47Tag());
    } else {
      targetLocale = locale.getBcp47Tag();
    }

    logger.info("processing locale for import: {}", targetLocale);
    Path targetPath =
        commandDirectories.getTargetDirectoryPath().resolve(fileMatch.getTargetPath(targetLocale));

    return targetPath;
  }
}
