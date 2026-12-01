package com.box.l10n.mojito.cli.command;

import com.box.l10n.mojito.apiclient.model.LocaleRepository;
import com.box.l10n.mojito.apiclient.model.RepositoryLocaleRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Groups the locales to import into levels, by their depth in the repository locale tree: the first
 * level has the locales whose parent is the root locale, the second level has their child locales,
 * etc.
 *
 * <p>The import of a child locale compares the translations with the current translations of its
 * parent locale. To get the same result as a sequential import, all the locales of a level must be
 * imported before the next level starts. The locales of one level don't depend on each other.
 */
public class ImportLocaleLevels {

  private ImportLocaleLevels() {}

  /**
   * @param repositoryLocales all the locales of the repository, with their parent locales
   * @param localesToImport the locales to import (without the root locale)
   * @return the locales to import grouped by level, first level first. Inside a level, the order of
   *     {@code localesToImport} is kept.
   */
  public static List<List<LocaleRepository>> group(
      Collection<RepositoryLocaleRepository> repositoryLocales,
      Collection<LocaleRepository> localesToImport) {

    Map<Long, Long> parentLocaleIdByLocaleId = new HashMap<>();
    for (RepositoryLocaleRepository repositoryLocale : repositoryLocales) {
      RepositoryLocaleRepository parentLocale = repositoryLocale.getParentLocale();
      parentLocaleIdByLocaleId.put(
          repositoryLocale.getLocale().getId(),
          parentLocale == null ? null : parentLocale.getLocale().getId());
    }

    TreeMap<Integer, List<LocaleRepository>> localesByDepth = new TreeMap<>();
    for (LocaleRepository locale : localesToImport) {
      int depth = getDepth(locale.getId(), parentLocaleIdByLocaleId);
      localesByDepth.computeIfAbsent(depth, d -> new ArrayList<>()).add(locale);
    }

    return new ArrayList<>(localesByDepth.values());
  }

  /** The root locale has depth 0, its child locales have depth 1, etc. */
  static int getDepth(Long localeId, Map<Long, Long> parentLocaleIdByLocaleId) {
    int depth = 0;
    Long parentLocaleId = parentLocaleIdByLocaleId.get(localeId);

    while (parentLocaleId != null) {
      depth++;
      if (depth > parentLocaleIdByLocaleId.size()) {
        throw new IllegalStateException("The parent locales have a cycle, locale id: " + localeId);
      }
      parentLocaleId = parentLocaleIdByLocaleId.get(parentLocaleId);
    }

    return depth;
  }
}
