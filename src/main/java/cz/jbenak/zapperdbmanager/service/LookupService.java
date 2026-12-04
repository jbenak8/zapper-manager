package cz.jbenak.zapperdbmanager.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.net.URI;
import java.util.Locale;

/**
 * Services which brief information about names can be looked up with. Wikipedia needs nothing; the others are
 * language models reached with an API key of the user. Wikipedia always stays behind them as a fallback.
 */
@Getter
@RequiredArgsConstructor
public enum LookupService {

    WIKIPEDIA("Wikipedie", "zdarma, bez registrace", null, null, null, null,
            "Hledá se v české a anglické Wikipedii. Zdarma, bez registrace a bez limitů. Zkratky a názvy psané "
                    + "bez diakritiky nebo dohromady ale často nenajde a kategorii jen odhaduje podle textu."),

    GEMINI("Google Gemini", "bezplatná úroveň",
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-3.8-flash", "low",
            "https://aistudio.google.com/apikey",
            "Jazykový model společnosti Google. Bezplatná úroveň má limit počtu dotazů za minutu a za den, "
                    + "aktuální hodnoty ukazuje Google AI Studio. Klíč vytvoříte po přihlášení účtem Google. Podle "
                    + "podmínek služby se dotazy uživatelů z EU nepoužívají k vylepšování produktů Googlu."),

    GROQ("Groq", "bezplatný plán",
            "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-120b", "low",
            "https://console.groq.com/keys",
            "Rychlá služba s otevřenými modely. Bezplatný plán dovoluje u výchozího modelu zhruba 1 000 dotazů "
                    + "denně. Klíč vytvoříte po registraci."),

    OPENROUTER("OpenRouter", "bezplatné modely",
            "https://openrouter.ai/api/v1/chat/completions", "google/gemma-4-31b-it:free", null,
            "https://openrouter.ai/settings/keys",
            "Rozcestník k modelům mnoha výrobců. Modely s příponou „:free“ jsou zdarma, bez dobitého kreditu "
                    + "nejvýše 50 dotazů denně. Jak se s dotazy nakládá, určuje poskytovatel zvoleného modelu."),

    CLAUDE("Claude Haiku 5.5", "placená služba", null, ClaudeInfoProvider.MODEL, null,
            "https://console.anthropic.com/settings/keys",
            "Jazykový model společnosti Anthropic. Placená služba: každý dotaz se účtuje z účtu, ke kterému "
                    + "klíč patří (zlomky centu).");

    /** Name of the service shown to the user. */
    private final String label;
    /** What the service costs, in two or three words. */
    private final String offer;
    /** Address of the chat completions interface; {@code null} for services reached in their own way. */
    private final String endpoint;
    /** Model asked unless the user chooses another one; {@code null} when the service has no models. */
    private final String defaultModel;
    /** How much the model should deliberate; {@code null} when the service has no such setting. */
    private final String reasoningEffort;
    /** Web page where the user creates the API key; {@code null} when no key is needed. */
    private final String keyPage;
    /** A few sentences for the user: what the service is, what it costs and its limits. */
    private final String description;

    /**
     * @return the service with the given identifier, Wikipedia when there is none.
     */
    public static LookupService byId(String id) {
        for (LookupService service : values()) {
            if (service.getId().equals(id)) {
                return service;
            }
        }
        return WIKIPEDIA;
    }

    /**
     * @return identifier the choice and the key of the service are stored under in the program database.
     */
    public String getId() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean needsKey() {
        return keyPage != null;
    }

    /**
     * @return true when the user may choose which model of the service is asked.
     */
    public boolean hasModelChoice() {
        return endpoint != null;
    }

    /**
     * @param apiKey key of the user
     * @param model  model to ask, blank for the default one
     * @return the model service ready to answer, {@code null} when it is Wikipedia or the key is missing
     */
    public InfoProvider createProvider(String apiKey, String model) {
        if (!needsKey() || apiKey == null || apiKey.isBlank()) {
            return null;
        }
        if (endpoint == null) {
            return new ClaudeInfoProvider(apiKey.strip());
        }
        return new ChatInfoProvider(label, URI.create(endpoint), modelOrDefault(model), apiKey.strip(),
                reasoningEffort);
    }

    /**
     * @return the given model, or the default one of the service when none is given.
     */
    public String modelOrDefault(String model) {
        return model == null || model.isBlank() ? defaultModel : model.strip();
    }

    @Override
    public String toString() {
        return label + " – " + offer;
    }
}
