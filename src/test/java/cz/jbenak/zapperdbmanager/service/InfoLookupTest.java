package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.service.CategoryGuesser.Kind;
import cz.jbenak.zapperdbmanager.service.WikipediaInfoProvider.Article;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InfoLookupTest {

    private static final String RESPONSE = """
            <?xml version="1.0"?>
            <api batchcomplete="">
              <query>
                <pages>
                  <page pageid="7" ns="0" title="Adenovirus (rozcestník)" index="1"
                        fullurl="https://cs.wikipedia.org/wiki/Adenovirus_(rozcestn%C3%ADk)">
                    <pageprops disambiguation=""/>
                    <extract xml:space="preserve">Adenovirus může být:</extract>
                  </page>
                  <page pageid="9" ns="0" title="Kočka domácí" index="2"
                        fullurl="https://cs.wikipedia.org/wiki/Ko%C4%8Dka_dom%C3%A1c%C3%AD">
                    <extract xml:space="preserve">Kočka domácí je domestikovaná šelma.</extract>
                  </page>
                  <page pageid="5" ns="0" title="Adenoviry" index="3"
                        fullurl="https://cs.wikipedia.org/wiki/Adenoviry">
                    <extract xml:space="preserve">Adenoviry jsou skupinou 57 sérotypů virů.
            Napadají vedle člověka i zvířata.</extract>
                  </page>
                </pages>
              </query>
            </api>
            """;

    // ---------------------------------------------------------------------------------------------- Wikipedia

    @Test
    void responseIsParsedInOrderOfRelevance() throws Exception {
        List<Article> articles = WikipediaInfoProvider.parse(RESPONSE);

        assertEquals(List.of("Adenovirus (rozcestník)", "Kočka domácí", "Adenoviry"),
                articles.stream().map(Article::title).toList());
        assertTrue(articles.get(0).disambiguation());
        assertEquals("https://cs.wikipedia.org/wiki/Adenoviry", articles.get(2).url());
    }

    @Test
    void bestArticleSkipsDisambiguationAndUnrelatedPages() throws Exception {
        Optional<Article> best = WikipediaInfoProvider.best("Adenovirus", WikipediaInfoProvider.parse(RESPONSE));

        assertEquals("Adenoviry", best.orElseThrow().title());
        assertTrue(WikipediaInfoProvider.best("Borrelioza", WikipediaInfoProvider.parse(RESPONSE)).isEmpty());
        assertTrue(WikipediaInfoProvider.parse("<api batchcomplete=\"\"/>").isEmpty());
    }

    @Test
    void namesAreCleanedForSearching() {
        assertEquals(List.of("CYTOMEGALOVIR 1", "CYTOMEGALOVIR"), WikipediaInfoProvider.queries("CYTOMEGALOVIR  1"));
        assertEquals(List.of("Lymska nemoc 7 (borrelia burgdorferi)", "Lymska nemoc"),
                WikipediaInfoProvider.queries("Lymska nemoc 7 (borrelia burgdorferi)"));
        assertEquals(List.of("Adenovirus"), WikipediaInfoProvider.queries(" Adenovirus "));
        // abbreviations are searched as prefixes, a distinctive word of a longer phrase alone as the last resort
        assertEquals(List.of("Pseudomonas aerugin.", "Pseudomonas aerugin", "Pseudomonas aerugin*", "Pseudomonas"),
                WikipediaInfoProvider.queries("Pseudomonas aerugin."));
        assertEquals(List.of("OCISTA OD AFLATOXINU", "AFLATOXINU"), WikipediaInfoProvider.queries("OCISTA OD AFLATOXINU"));
        // device codes and short labels have nothing to search for
        assertTrue(WikipediaInfoProvider.queries("0HC044").isEmpty());
        assertTrue(WikipediaInfoProvider.queries("QM h1").isEmpty());
        assertTrue(WikipediaInfoProvider.queries("B6").isEmpty());
    }

    @Test
    void relatedIgnoresDiacriticsAndCase() {
        assertTrue(WikipediaInfoProvider.related("Bercovy vred", "Bércový vřed", false));
        assertTrue(WikipediaInfoProvider.related("Hantavir", "Hantavirus", false));
        assertFalse(WikipediaInfoProvider.related("Hantavir", "Kočka domácí", false));
        // an article under another name counts only when its text mentions every word of the query
        assertTrue(WikipediaInfoProvider.related("Trichomonas Vaginalis", "Bičenka poševní (Trichomonas vaginalis)", true));
        assertFalse(WikipediaInfoProvider.related("Strept* Haemolyt*", "Exotoxin je toxin streptokoků", true));
        assertFalse(WikipediaInfoProvider.related("B6", "B6 je vitamín", true));
    }

    @Test
    void summaryKeepsTwoWholeSentences() {
        assertEquals("Ledvina (lat. ren, řec. nefros) je párový orgán. Filtruje krev.",
                WikipediaInfoProvider.summary("Ledvina (lat. ren, řec. nefros) je párový orgán.  Filtruje krev. Třetí věta."));
        assertEquals("Hantavirus je tzv. rod virů. Patří do čeledi Hantaviridae.",
                WikipediaInfoProvider.summary("Hantavirus je tzv. rod virů. Patří do čeledi Hantaviridae. A dál."));
        assertEquals("Jediná věta bez konce", WikipediaInfoProvider.summary(" Jediná věta bez konce "));
    }

    // ---------------------------------------------------------------------------------------------- categories

    @Test
    void kindIsGuessedFromWhatIsMentionedFirst() {
        assertEquals(Optional.of(Kind.VIRUS), CategoryGuesser.guess("Adenovirus",
                "Adenoviry (čeleď Adenoviridae) jsou běžné neobalené viry, které způsobují respirační onemocnění."));
        assertEquals(Optional.of(Kind.VIRUS), CategoryGuesser.guess("CMV", "Cytomegalovirus je rod virů."));
        assertEquals(Optional.of(Kind.DISEASE), CategoryGuesser.guess("Pasovy opar",
                "Pásový opar je infekční kožní onemocnění vyvolané herpetickým virem."));
        assertEquals(Optional.of(Kind.DISEASE), CategoryGuesser.guess("Lymska nemoc",
                "Lymeská nemoc je bakteriální infekce."));
        assertEquals(Optional.of(Kind.BACTERIUM), CategoryGuesser.guess("Borrelia burgdorferi",
                "Borrelia burgdorferi je bakterie způsobující lymeskou boreliózu."));
        assertEquals(Optional.of(Kind.BACTERIUM), CategoryGuesser.guess("Streptokok", null));
        assertEquals(Optional.of(Kind.TOXIN), CategoryGuesser.guess("OCISTA OD AFLATOXINU", null));
        assertEquals(Optional.of(Kind.DISEASE), CategoryGuesser.guess("Toxoplasmosa",
                "Toxoplazmóza je parazitární onemocnění člověka a zvířat."));
        // Latin species names ending with -osa are not diseases
        assertEquals(Optional.of(Kind.BACTERIUM), CategoryGuesser.guess("Pseudomonas aerugin.",
                "Pseudomonas aeruginosa je pohyblivá gramnegativní bakterie."));
        assertEquals(Optional.of(Kind.DISEASE), CategoryGuesser.guess("Zanet dasni gingivitis", null));
    }

    @Test
    void nothingIsGuessedWithoutTypicalWords() {
        assertEquals(Optional.empty(), CategoryGuesser.guess("Motolice", "Motolice jsou třída bezobratlých živočichů."));
        assertEquals(Optional.empty(), CategoryGuesser.guess("Glukoza", "Glukóza je monosacharid."));
        assertEquals(Optional.empty(), CategoryGuesser.guess("B6", null));
        assertEquals(Optional.empty(), CategoryGuesser.guess(null, null));
    }
}
