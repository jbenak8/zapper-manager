package cz.jbenak.zapperdbmanager.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * What a language model is asked about a name and how its answer is read. Shared by all model services, so
 * that every one of them describes names in the same style and puts them into the same categories.
 */
final class ModelAnswers {

    /** Value of the category field meaning that no category fits. */
    static final String NO_CATEGORY = "nezařazeno";

    static final String SYSTEM_PROMPT = """
            Pomáháš v aplikaci pro správu souborů frekvenčních programů. Dostaneš název jedné položky takového \
            souboru: obvykle jde o patogen (vir, bakterii, parazita, plíseň), toxin, nemoc či zdravotní potíž, \
            orgán nebo program na podporu organismu. Názvy bývají psané bez diakritiky, velkými písmeny, zkrácené, \
            psané dohromady nebo doplněné číslem.

            Urči, co název označuje, a napiš o tom česky jednu až dvě věcné encyklopedické věty. Vzor stylu: \
            „Adenoviry (čeleď Adenoviridae) jsou běžné neobalené viry s dvouřetězcovou DNA, které nejčastěji \
            způsobují mírná respirační onemocnění, záněty spojivek nebo střevní potíže.“ Popisuj jen to, co název \
            označuje; nepiš o frekvencích, přístroji ani o léčbě a nedávej zdravotní doporučení.

            Zařaď název do jedné z nabídnutých kategorií. Když žádná nesedí, použij hodnotu „nezařazeno“.

            Pokud název nejde rozumně určit (kód přístroje, nic neříkající zkratka), nastav known na false, \
            summary nech prázdné a nic si nedomýšlej.""";

    /** Added for services which do not have to enforce the layout of the answer. */
    static final String JSON_INSTRUCTION = """
            Odpověz pouze jedním objektem JSON bez dalšího textu, s klíči known (true nebo false), summary (text) \
            a category (jedna z nabídnutých kategorií nebo „nezařazeno“).""";

    /** Messages for the user and the beginning of the stored source, the same for all model services. */
    static final String REFUSED = "Model na tento dotaz odmítl odpovědět.";
    static final String TRUNCATED = "Odpověď modelu byla zkrácena a nelze ji použít.";
    static final String GENERATED_BY = "Vygenerováno modelem ";

    private static final String UNREADABLE = "Odpovědi modelu nelze porozumět.";
    /** Fields of the structured answer of the model. */
    private static final String FIELD_KNOWN = "known";
    private static final String FIELD_SUMMARY = "summary";
    private static final String FIELD_CATEGORY = "category";
    private static final String TYPE = "type";
    private static final String DESCRIPTION = "description";

    private ModelAnswers() {
    }

    /**
     * @return the question sent to the model: the name and the categories it may be put into.
     */
    static String question(String term, List<String> categories) {
        return "Název: " + term.strip() + "\nKategorie: " + String.join(", ", categories);
    }

    /**
     * Fills in the JSON schema of the answer: whether the name is known, its description and one of the
     * offered categories.
     */
    static void describeAnswer(ObjectNode schema, List<String> categories) {
        schema.put(TYPE, "object");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject(FIELD_KNOWN).put(TYPE, "boolean")
                .put(DESCRIPTION, "true, pokud je zřejmé, co název označuje");
        properties.putObject(FIELD_SUMMARY).put(TYPE, "string")
                .put(DESCRIPTION, "jedna až dvě české věty o tom, co název označuje");
        ObjectNode category = properties.putObject(FIELD_CATEGORY);
        category.put(TYPE, "string");
        ArrayNode choices = category.putArray("enum");
        categories.forEach(choices::add);
        choices.add(NO_CATEGORY);
        schema.putArray("required").add(FIELD_KNOWN).add(FIELD_SUMMARY).add(FIELD_CATEGORY);
        schema.put("additionalProperties", false);
    }

    /**
     * Reads the answer of the model.
     *
     * @param text        text produced by the model: the JSON object, possibly wrapped in other text
     * @param sourceTitle what is stored as the source of the description
     * @return the description; empty when the model does not know the name
     * @throws IOException when the text holds no readable answer
     */
    static Optional<InfoResult> read(ObjectMapper mapper, String text, List<String> categories, String sourceTitle)
            throws IOException {
        JsonNode answer = answerObject(mapper, text == null ? "" : text.strip());
        String summary = answer.path(FIELD_SUMMARY).asText("").strip();
        if (!answer.path(FIELD_KNOWN).asBoolean(false) || summary.isEmpty()) {
            return Optional.empty();
        }
        String wanted = answer.path(FIELD_CATEGORY).asText("").strip();
        String category = categories.stream().filter(wanted::equalsIgnoreCase).findFirst().orElse(null);
        return Optional.of(new InfoResult(summary, sourceTitle, null, category, null));
    }

    private static JsonNode answerObject(ObjectMapper mapper, String text) throws IOException {
        JsonNode answer = objectOrNull(mapper, text);
        if (answer == null) {
            // models not held to the layout like to wrap the object in a code block or a sentence
            int start = text.lastIndexOf('{');
            int end = text.lastIndexOf('}');
            answer = start >= 0 && end > start ? objectOrNull(mapper, text.substring(start, end + 1)) : null;
        }
        if (answer == null) {
            throw new IOException(UNREADABLE);
        }
        return answer;
    }

    private static JsonNode objectOrNull(ObjectMapper mapper, String text) {
        try {
            JsonNode node = mapper.readTree(text);
            return node != null && node.isObject() ? node : null;
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
