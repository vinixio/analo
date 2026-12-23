' ANALO catalog core, read side: what the UI asks for (category summaries, items, stream URLs, memory).
' Methods of the object built by Catalog_create (CatalogCore.brs); `m` is the core.

' Category summaries for the UI, with the layout applied (hidden removed, household order). Items are not copied.
' Each entry: { id, name, itemCount (-1 while unknown), loaded, stale, failed, errorKey }.
function Catalog_categories(sectionKey as String) as Object
    sec = m.sections[sectionKey]
    if sec = invalid then return []
    section = m.layout[sectionKey]
    visible = []
    for each c in sec.categories
        if not section.hiddenCategories.DoesExist(c.id) then
            shown = -1
            if c.loaded or c.stale then
                shown = c.items.Count()
                if section.hiddenItems.Count() > 0 then shown = CatalogLayout_filterHidden(c.items, section.hiddenItems).Count()
            end if
            ' A category that turned out empty is not listed (Android lists categories with items only).
            if not (c.loaded and shown = 0) then
                errKey = ""
                if c.error <> invalid then errKey = c.error.localeKey
                visible.Push({ id: c.id, name: c.name, itemCount: shown, loaded: c.loaded, stale: c.stale, failed: c.failed, errorKey: errKey })
            end if
        end if
    end for
    return CatalogLayout_orderedBy(visible, section.categoryOrder)
end function

' Items of one category with the layout applied. Empty until the category is loaded (call request() first).
function Catalog_items(sectionKey as String, categoryId as String) as Object
    sec = m.sections[sectionKey]
    if sec = invalid then return []
    c = sec.byId[categoryId]
    if c = invalid then return []
    if m.layout[sectionKey].hiddenCategories.DoesExist(categoryId) then return []
    return CatalogLayout_arrangeItems(m.layout, sectionKey, categoryId, c.items)
end function

' The whole section as Android's applyLive / applyMovies / applySeries returns it: [ { id, name, items } ] for the
' categories that have items, layout applied. For tests and small catalogs; the UI uses categories() and items().
function Catalog_view(sectionKey as String) as Object
    sec = m.sections[sectionKey]
    if sec = invalid then return []
    raw = []
    for each c in sec.categories
        if c.loaded or c.stale then
            if c.items.Count() > 0 then raw.Push({ id: c.id, name: c.name, items: c.items })
        end if
    end for
    if sectionKey = "live" then return CatalogLayout_applyLive(m.layout, raw)
    if sectionKey = "movies" then return CatalogLayout_applyMovies(m.layout, raw)
    return CatalogLayout_applySeries(m.layout, raw)
end function

' True while data is served from an expired snapshot that has not been replaced yet.
function Catalog_isStale() as Boolean
    for each key in m.sections
        if m.sections[key].restoredStale then return true
    end for
    return false
end function

' { categories, loaded, items, pending } for a progress indicator.
function Catalog_progress() as Object
    cats = 0
    loaded = 0
    items = 0
    for each key in m.sections
        for each c in m.sections[key].categories
            cats = cats + 1
            if c.loaded then
                loaded = loaded + 1
                items = items + c.items.Count()
            end if
        end for
    end for
    return { categories: cats, loaded: loaded, items: items, pending: m.inflightCount + m.urgent.Count() + m.background.Count() }
end function

' ---- stream URLs --------------------------------------------------------------------------------------------------

' Playable URL for a content id, or invalid. SECRET-BEARING: never log it, never keep it in UI state, and call it only
' after the authorization check for the active profile (docs/ROKU.md section 6). Sources, in order: the locator map
' (M3U channels, Xtream movies, registered episodes), then the Xtream live pattern
' {server}/live/U/P/<id>.m3u8, exactly as Android builds it. A live id the household hid is refused; an id that is
' not in a fully loaded live section is refused; while live is still loading, an unknown id is allowed (the caller's
' authorization decides), because the category that contains it may simply not be fetched yet.
function Catalog_resolveUrl(contentId as String) as Dynamic
    url = m.locators[contentId]
    if url <> invalid then return url
    if m.source = invalid or m.source.type <> "xtream" then return invalid
    if Left(contentId, 8) <> "xt:live:" then return invalid
    if m.layout.live.hiddenItems.DoesExist(contentId) then return invalid
    streamId = Mid(contentId, 9)
    if streamId = "" then return invalid
    sec = m.sections["live"]
    if sec <> invalid then
        allLoaded = sec.catsDone
        for each c in sec.categories
            if not c.loaded and not c.stale and not sec.filter.hidden.DoesExist(c.id) then allLoaded = false
            if c.loaded or c.stale then
                for each it in c.items
                    if it.id = contentId then return Catalog_livePattern(m.source, streamId)
                end for
            end if
        end for
        if allLoaded then return invalid
    end if
    return Catalog_livePattern(m.source, streamId)
end function

function Catalog_livePattern(src as Object, streamId as String) as String
    base = src.server.Trim()
    while Right(base, 1) = "/"
        base = Left(base, Len(base) - 1)
    end while
    return base + "/live/" + Providers_pathEncode(src.username) + "/" + Providers_pathEncode(src.password) + "/" + Providers_pathEncode(streamId) + ".m3u8"
end function

' For URLs resolved elsewhere (episodes from a series detail request). Never persisted.
sub Catalog_registerLocator(contentId as String, url as String)
    m.locators[contentId] = url
end sub

' ---- memory -------------------------------------------------------------------------------------------------------

' Approximate memory held by the catalog, as an ESTIMATE: string lengths plus a configurable per-record overhead
' (itemOverheadBytes, locatorOverheadBytes). The overhead is a guess until the Phase 0 spike measures it with the
' Resource Monitor. Items are stored once, so `copies` is always 1.
function Catalog_memory() as Object
    items = 0
    cats = 0
    bytes = 0
    ovh = m.cfg.itemOverheadBytes
    for each key in m.sections
        for each c in m.sections[key].categories
            cats = cats + 1
            bytes = bytes + Len(c.id) + Len(c.name) + 96
            for each it in c.items
                items = items + 1
                bytes = bytes + ovh
                for each field in it
                    v = it[field]
                    if GetInterface(v, "ifString") <> invalid then bytes = bytes + Len(v)
                end for
            end for
        end for
    end for
    for each k in m.locators
        bytes = bytes + Len(k) + Len(m.locators[k]) + m.cfg.locatorOverheadBytes
    end for
    return { items: items, categories: cats, locators: m.locators.Count(), approxBytes: bytes, estimated: true, copies: 1, nearLimit: items >= m.cfg.maxItemsEstimateWarn }
end function
