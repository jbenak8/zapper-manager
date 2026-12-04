package cz.jbenak.zapperdbmanager.service;

/**
 * Which service brief information is looked up with, kept among the settings in the program database
 * together with the API key and the chosen model of every service.
 */
public final class LookupSettings {

    private static final String SERVICE = "lookup.service";
    private static final String KEY_SUFFIX = ".api.key";
    private static final String MODEL_SUFFIX = ".model";

    private final AnnotationService store;

    public LookupSettings(AnnotationService store) {
        this.store = store;
    }

    /**
     * @return the chosen service; Wikipedia when nothing was chosen or the chosen service has no key.
     */
    public LookupService service() {
        String id = store.getSetting(SERVICE);
        // before the choice of services existed, a stored key of the Claude API meant Claude
        LookupService service = id == null ? LookupService.CLAUDE : LookupService.byId(id);
        return service.needsKey() && apiKey(service) == null ? LookupService.WIKIPEDIA : service;
    }

    /**
     * @return stored API key of the service, {@code null} when there is none.
     */
    public String apiKey(LookupService service) {
        return service.needsKey() ? store.getSetting(service.getId() + KEY_SUFFIX) : null;
    }

    /**
     * @return model of the service to ask: the one chosen by the user or the default one.
     */
    public String model(LookupService service) {
        return service.modelOrDefault(service.hasModelChoice() ? store.getSetting(service.getId() + MODEL_SUFFIX)
                : null);
    }

    /**
     * Stores the choice of the service with its key and model. Keys and models of the other services stay
     * as they are, so the user can switch between services without typing them again.
     *
     * @param apiKey key of the service, blank removes the stored one
     * @param model  model to ask, blank or the default one removes the stored choice
     */
    public void store(LookupService service, String apiKey, String model) {
        store.setSetting(SERVICE, service.getId());
        if (service.needsKey()) {
            store.setSetting(service.getId() + KEY_SUFFIX, apiKey);
        }
        if (service.hasModelChoice()) {
            // the default is not stored, so that a later change of it reaches the user
            boolean custom = model != null && !model.strip().equals(service.getDefaultModel());
            store.setSetting(service.getId() + MODEL_SUFFIX, custom ? model : null);
        }
    }

    /**
     * @return the model service to ask before Wikipedia, {@code null} when only Wikipedia is used.
     */
    public InfoProvider createProvider() {
        LookupService service = service();
        return service.createProvider(apiKey(service), model(service));
    }
}
