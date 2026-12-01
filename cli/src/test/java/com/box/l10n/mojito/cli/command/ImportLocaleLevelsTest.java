package com.box.l10n.mojito.cli.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.box.l10n.mojito.apiclient.model.LocaleRepository;
import com.box.l10n.mojito.apiclient.model.RepositoryLocaleRepository;
import java.util.List;
import org.junit.Test;

public class ImportLocaleLevelsTest {

  RepositoryLocaleRepository en = repositoryLocale(1L, "en", null);
  RepositoryLocaleRepository frFR = repositoryLocale(2L, "fr-FR", en);
  RepositoryLocaleRepository frCA = repositoryLocale(3L, "fr-CA", frFR);
  RepositoryLocaleRepository jaJP = repositoryLocale(4L, "ja-JP", en);
  RepositoryLocaleRepository frCAChild = repositoryLocale(5L, "fr-CA-x-child", frCA);

  List<RepositoryLocaleRepository> repositoryLocales = List.of(en, frFR, frCA, jaJP, frCAChild);

  @Test
  public void groupsLocalesByDepthInTheLocaleTree() {
    List<List<LocaleRepository>> levels =
        ImportLocaleLevels.group(
            repositoryLocales,
            List.of(frFR.getLocale(), jaJP.getLocale(), frCA.getLocale(), frCAChild.getLocale()));

    assertEquals(
        List.of(List.of("fr-FR", "ja-JP"), List.of("fr-CA"), List.of("fr-CA-x-child")),
        toBcp47Tags(levels));
  }

  @Test
  public void keepsTheOrderOfTheLocalesInsideALevel() {
    List<List<LocaleRepository>> levels =
        ImportLocaleLevels.group(repositoryLocales, List.of(jaJP.getLocale(), frFR.getLocale()));

    assertEquals(List.of(List.of("ja-JP", "fr-FR")), toBcp47Tags(levels));
  }

  @Test
  public void groupsOnlyTheLocalesToImport() {
    // For example when --locale-mapping removes the parent locale
    List<List<LocaleRepository>> levels =
        ImportLocaleLevels.group(repositoryLocales, List.of(frCA.getLocale(), jaJP.getLocale()));

    assertEquals(List.of(List.of("ja-JP"), List.of("fr-CA")), toBcp47Tags(levels));
  }

  @Test
  public void noLocalesToImport() {
    assertTrue(ImportLocaleLevels.group(repositoryLocales, List.of()).isEmpty());
  }

  @Test(expected = IllegalStateException.class)
  public void failsIfTheParentLocalesHaveACycle() {
    RepositoryLocaleRepository a = repositoryLocale(10L, "a", null);
    RepositoryLocaleRepository b = repositoryLocale(11L, "b", a);
    a.setParentLocale(b);

    ImportLocaleLevels.group(List.of(a, b), List.of(b.getLocale()));
  }

  static RepositoryLocaleRepository repositoryLocale(
      Long localeId, String bcp47Tag, RepositoryLocaleRepository parentLocale) {
    LocaleRepository locale = new LocaleRepository();
    locale.setId(localeId);
    locale.setBcp47Tag(bcp47Tag);

    RepositoryLocaleRepository repositoryLocale = new RepositoryLocaleRepository();
    repositoryLocale.setLocale(locale);
    repositoryLocale.setParentLocale(parentLocale);
    return repositoryLocale;
  }

  static List<List<String>> toBcp47Tags(List<List<LocaleRepository>> levels) {
    return levels.stream()
        .map(level -> level.stream().map(LocaleRepository::getBcp47Tag).toList())
        .toList();
  }
}
