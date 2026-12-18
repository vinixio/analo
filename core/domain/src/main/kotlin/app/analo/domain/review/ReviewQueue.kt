package app.analo.domain.review

import app.analo.domain.catalog.ContentId

/**
 * Review queue for newly imported content (PRD F06). The administrator's "reviewed" set only grows through an
 * explicit decision (allow or hide); an import never marks anything as reviewed. Restricted profiles keep
 * not seeing unreviewed items because default-deny already applies to them.
 */
object ReviewQueue {
    /** Catalog ids the administrator has not decided on yet, in catalog order and without duplicates. */
    fun pending(catalogIds: Collection<ContentId>, reviewed: Set<ContentId>): List<ContentId> =
        catalogIds.filter { it !in reviewed }.distinct()

    fun markReviewed(reviewed: Set<ContentId>, ids: Collection<ContentId>): Set<ContentId> = reviewed + ids

    /**
     * Drops reviewed ids that left the catalog. An empty catalog (failed or empty import) never prunes, so a
     * transient failure cannot make already reviewed items look new again.
     */
    fun forgetUnknown(reviewed: Set<ContentId>, catalogIds: Collection<ContentId>): Set<ContentId> =
        if (catalogIds.isEmpty()) reviewed else reviewed.intersect(catalogIds.toSet())
}
