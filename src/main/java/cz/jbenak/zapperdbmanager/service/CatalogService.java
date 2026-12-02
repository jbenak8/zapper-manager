package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;

import java.util.List;

/**
 * Takes over groups and pathogens into a catalog.
 */
public final class CatalogService {

    /**
     * @param groupsCreated number of groups newly created in the catalog
     * @param itemsAdded    number of pathogens added to the catalog
     */
    public record AddResult(int groupsCreated, int itemsAdded) {
    }

    private CatalogService() {
    }

    /**
     * Adds copies of the given blocks to the catalog. Pathogens are appended in their original order and
     * nothing is deduplicated, because a repeated line is a legitimate repeated step of a program.
     *
     * @param catalog         catalog to be extended
     * @param blocks          groups with the pathogens to take over (a block may be a part of its source group)
     * @param targetGroupName name of the catalog group receiving all pathogens, or {@code null} to keep the
     *                        names of the source groups; groups missing in the catalog are created
     */
    public static AddResult add(EtdflDocument catalog, List<Group> blocks, String targetGroupName) {
        int groupsCreated = 0;
        int itemsAdded = 0;
        for (Group block : blocks) {
            String name = targetGroupName != null ? targetGroupName : block.getName();
            Group target = findGroup(catalog, name);
            if (target == null) {
                target = new Group();
                target.setName(name);
                catalog.getGroups().add(target);
                groupsCreated++;
            }
            for (Pathogen pathogen : block.getPathogens()) {
                target.getPathogens().add(CatalogConverter.copyOf(pathogen));
                itemsAdded++;
            }
        }
        if (groupsCreated > 0 || itemsAdded > 0) {
            catalog.touch();
        }
        return new AddResult(groupsCreated, itemsAdded);
    }

    /**
     * @return first group of the given name (ignoring case and surrounding spaces) or {@code null}.
     */
    public static Group findGroup(EtdflDocument catalog, String name) {
        if (name == null) {
            return null;
        }
        for (Group group : catalog.getGroups()) {
            if (group.getName() != null && group.getName().strip().equalsIgnoreCase(name.strip())) {
                return group;
            }
        }
        return null;
    }
}
