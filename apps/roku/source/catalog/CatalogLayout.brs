' ANALO catalog layout: the household organization overlay (hidden categories and items, category and item order,
' channel numbers). Source of truth: core/domain CatalogLayout.kt (apply and edit logic) and
' core/providers sync/SyncCodec.kt (the wire format and its strict validation). Behavior must stay identical.
'
' A layout is a plain associative array:
'     { live: section, movies: section, series: section, numbers: { contentId: Integer } }
'     section: { hiddenCategories: { id: true }, hiddenItems: { id: true }, categoryOrder: [id], itemOrder: { categoryId: [id] } }
' Sets are case-sensitive associative arrays. Kinds are "live", "movies", "series" (Android CatalogKind).
'
' The layout is an overlay: unknown ids are ignored, content that is not mentioned keeps the source order and is
' appended after what the user arranged. It is global (not per profile) and applies before any parental policy.
'
' Memory: arrange functions return new arrays that hold references to the SAME item records as the source
' categories; only a channel whose number is overridden is copied (Android copies the same way). Nothing here
' duplicates the catalog.
'
' Pure functions, no networking, no registry, no logging.

function CatalogLayout_maxNumber() as Integer
    return 9999
end function

function CatalogLayout_emptySection() as Object
    s = { hiddenCategories: {}, hiddenItems: {}, categoryOrder: [], itemOrder: {} }
    s.hiddenCategories.SetModeCaseSensitive()
    s.hiddenItems.SetModeCaseSensitive()
    s.itemOrder.SetModeCaseSensitive()
    return s
end function

function CatalogLayout_empty() as Object
    layout = { live: CatalogLayout_emptySection(), movies: CatalogLayout_emptySection(), series: CatalogLayout_emptySection(), numbers: {} }
    layout.numbers.SetModeCaseSensitive()
    return layout
end function

function CatalogLayout_sectionIsEmpty(s as Object) as Boolean
    return s.hiddenCategories.Count() = 0 and s.hiddenItems.Count() = 0 and s.categoryOrder.Count() = 0 and s.itemOrder.Count() = 0
end function

function CatalogLayout_isEmpty(layout as Object) as Boolean
    return CatalogLayout_sectionIsEmpty(layout.live) and CatalogLayout_sectionIsEmpty(layout.movies) and CatalogLayout_sectionIsEmpty(layout.series) and layout.numbers.Count() = 0
end function

' ---- decoding (SyncCodec.decodeLayout) ----------------------------------------------------------------------------

' Decodes the sync record payload (JSON text, or already parsed JSON). Anything malformed, oversized or out of range
' yields invalid: the cloud is untrusted input. Missing sections decode as empty.
function CatalogLayout_fromJson(raw as Dynamic) as Dynamic
    json = raw
    if GetInterface(raw, "ifString") <> invalid then json = ParseJson(raw)
    if Type(json) <> "roAssociativeArray" then return invalid
    state = { budget: 60000, ok: true }
    layout = CatalogLayout_empty()
    kinds = ["live", "movies", "series"]
    for each kind in kinds
        sec = CatalogLayout_decodeSection(json[kind], state)
        if sec = invalid then return invalid
        layout[kind] = sec
    end for
    num = json.num
    if num <> invalid then
        if Type(num) <> "roAssociativeArray" then return invalid
        if num.Count() > 20000 then return invalid
        for each key in num
            n = num[key]
            t = Type(n)
            if t <> "Integer" and t <> "roInt" and t <> "LongInteger" and t <> "roLongInteger" then return invalid
            if Len(key) = 0 or Len(key) > 256 then return invalid
            if n < 1 or n > 9999 then return invalid
            layout.numbers[key] = n
        end for
    end if
    return layout
end function

function CatalogLayout_decodeIds(a as Dynamic, state as Object) as Dynamic
    if a = invalid then return []
    if Type(a) <> "roArray" then return invalid
    state.budget = state.budget - a.Count()
    if state.budget < 0 then return invalid
    out = []
    for each e in a
        if GetInterface(e, "ifString") = invalid then return invalid
        if Len(e) = 0 or Len(e) > 256 then return invalid
        out.Push(e)
    end for
    return out
end function

function CatalogLayout_decodeSection(e as Dynamic, state as Object) as Dynamic
    sec = CatalogLayout_emptySection()
    if e = invalid then return sec
    if Type(e) <> "roAssociativeArray" then return invalid
    if e.io <> invalid then
        if Type(e.io) <> "roAssociativeArray" then return invalid
        for each key in e.io
            if Len(key) = 0 or Len(key) > 256 then return invalid
            ids = CatalogLayout_decodeIds(e.io[key], state)
            if ids = invalid then return invalid
            sec.itemOrder[key] = CatalogLayout_distinct(ids)
        end for
    end if
    hc = CatalogLayout_decodeIds(e.hc, state)
    if hc = invalid then return invalid
    hi = CatalogLayout_decodeIds(e.hi, state)
    if hi = invalid then return invalid
    co = CatalogLayout_decodeIds(e.co, state)
    if co = invalid then return invalid
    for each id in hc
        sec.hiddenCategories[id] = true
    end for
    for each id in hi
        sec.hiddenItems[id] = true
    end for
    sec.categoryOrder = co
    return sec
end function

function CatalogLayout_distinct(ids as Object) as Object
    seen = {}
    seen.SetModeCaseSensitive()
    out = []
    for each id in ids
        if not seen.DoesExist(id) then
            seen[id] = true
            out.Push(id)
        end if
    end for
    return out
end function

' ---- applying (CatalogLayout.applyLive / applyMovies / applySeries) -----------------------------------------------

' Category records are { id, name, <itemsKey>: [items] } (extra fields are kept). itemsKey is "items" for the
' Xtream mapper output and "channels" for the M3U parser output.
function CatalogLayout_applyLive(layout as Object, categories as Object, itemsKey = "items" as String) as Object
    out = CatalogLayout_arrange(categories, layout.live, itemsKey)
    if layout.numbers.Count() > 0 then
        for each c in out
            c[itemsKey] = CatalogLayout_numbered(c[itemsKey], layout.numbers)
        end for
    end if
    return out
end function

function CatalogLayout_applyMovies(layout as Object, categories as Object, itemsKey = "items" as String) as Object
    return CatalogLayout_arrange(categories, layout.movies, itemsKey)
end function

function CatalogLayout_applySeries(layout as Object, categories as Object, itemsKey = "items" as String) as Object
    return CatalogLayout_arrange(categories, layout.series, itemsKey)
end function

' Applies one section's layout to one category's items (hidden items, order, and numbers for live). Used when a
' category is read on demand. Returns a new array of references; the input array is not changed.
function CatalogLayout_arrangeItems(layout as Object, kind as String, categoryId as String, items as Object) as Object
    section = layout[kind]
    shown = CatalogLayout_filterHidden(items, section.hiddenItems)
    order = section.itemOrder[categoryId]
    if order <> invalid then shown = CatalogLayout_ordered(shown, order)
    if kind = "live" and layout.numbers.Count() > 0 then shown = CatalogLayout_numbered(shown, layout.numbers)
    return shown
end function

' Applies number overrides. The input array is never changed: it is copied on the first override, and only the
' overridden records are copied.
function CatalogLayout_numbered(items as Object, numbers as Object) as Object
    out = items
    copied = false
    for i = 0 to items.Count() - 1
        n = numbers[items[i].id]
        if n <> invalid then
            if not copied then
                out = CatalogLayout_copyArray(items)
                copied = true
            end if
            out[i] = CatalogLayout_withNumber(items[i], n)
        end if
    end for
    return out
end function

function CatalogLayout_copyArray(items as Object) as Object
    out = []
    for each it in items
        out.Push(it)
    end for
    return out
end function

function CatalogLayout_withNumber(item as Object, n as Integer) as Object
    copy = {}
    for each key in item
        copy[key] = item[key]
    end for
    copy.number = n
    return copy
end function

function CatalogLayout_filterHidden(items as Object, hiddenItems as Object) as Object
    if hiddenItems.Count() = 0 then return items
    shown = []
    for each it in items
        if not hiddenItems.DoesExist(it.id) then shown.Push(it)
    end for
    return shown
end function

function CatalogLayout_arrange(categories as Object, section as Object, itemsKey as String) as Object
    visible = []
    for each c in categories
        if not section.hiddenCategories.DoesExist(c.id) then visible.Push(c)
    end for
    ordered = CatalogLayout_orderedBy(visible, section.categoryOrder)
    out = []
    for each c in ordered
        shown = CatalogLayout_filterHidden(c[itemsKey], section.hiddenItems)
        order = section.itemOrder[c.id]
        if order <> invalid then shown = CatalogLayout_ordered(shown, order)
        copy = {}
        for each key in c
            copy[key] = c[key]
        end for
        copy[itemsKey] = shown
        out.Push(copy)
    end for
    return out
end function

function CatalogLayout_orderedBy(records as Object, order as Object) as Object
    return CatalogLayout_ordered(records, order)
end function

' Listed ids first in the listed order; everything else after, in its original order. A repeated id in `order`
' counts at its first position (Kotlin putIfAbsent). Only records whose id is listed are bucketed.
function CatalogLayout_ordered(records as Object, order as Object) as Object
    if order.Count() = 0 then return records
    listedSet = {}
    listedSet.SetModeCaseSensitive()
    for each oid in order
        if GetInterface(oid, "ifString") <> invalid then listedSet[oid] = true
    end for
    buckets = {}
    buckets.SetModeCaseSensitive()
    rest = []
    for each r in records
        if listedSet.DoesExist(r.id) then
            b = buckets[r.id]
            if b = invalid then
                buckets[r.id] = [r]
            else
                b.Push(r)
            end if
        else
            rest.Push(r)
        end if
    end for
    out = []
    taken = {}
    taken.SetModeCaseSensitive()
    for each oid in order
        if GetInterface(oid, "ifString") <> invalid and not taken.DoesExist(oid) then
            taken[oid] = true
            b = buckets[oid]
            if b <> invalid then
                for each r in b
                    out.Push(r)
                end for
            end if
        end if
    end for
    for each r in rest
        out.Push(r)
    end for
    return out
end function

' ---- ingest filter ------------------------------------------------------------------------------------------------

' Options object for XtreamMapper / M3uParser: categories hidden by the layout are dropped before they are stored.
' The returned object keeps a reference to the section's hidden set, so it follows later layout changes made by
' replacing `filter.hidden`.
function CatalogLayout_ingestFilter(layout as Object, kind as String) as Object
    return { hidden: layout[kind].hiddenCategories, isCategoryVisible: CatalogLayout_isVisibleCategory }
end function

function CatalogLayout_isVisibleCategory(categoryId as String, categoryName as String) as Boolean
    return not m.hidden.DoesExist(categoryId)
end function

' ---- numbers ------------------------------------------------------------------------------------------------------

' Number shown for a channel: the layout override, else the source number, else invalid.
function CatalogLayout_effectiveNumber(layout as Object, channel as Object) as Dynamic
    n = layout.numbers[channel.id]
    if n <> invalid then return n
    return channel.number
end function

' Gives `id` the number `wanted`. If another channel of `channels` shows that number, the two swap, so numbers stay
' unique. Returns { layout, swappedWith } (swappedWith is invalid when nothing swapped), or invalid when `wanted` is
' not a valid number or `id` is not in `channels`.
function CatalogLayout_assignNumber(layout as Object, channels as Object, id as String, wanted as Integer) as Dynamic
    if wanted < 1 or wanted > 9999 then return invalid
    mine = invalid
    for each c in channels
        if c.id = id then
            mine = c
            exit for
        end if
    end for
    if mine = invalid then return invalid
    current = CatalogLayout_effectiveNumber(layout, mine)
    if current = wanted then return { layout: layout, swappedWith: invalid }
    owner = invalid
    for each c in channels
        if c.id <> id then
            n = CatalogLayout_effectiveNumber(layout, c)
            if n = wanted then
                owner = c
                exit for
            end if
        end if
    end for
    updated = CatalogLayout_clone(layout)
    updated.numbers[id] = wanted
    if owner <> invalid then
        ' The previous owner takes my old number; a channel without a number simply loses its own.
        if current <> invalid then
            updated.numbers[owner.id] = current
        else
            updated.numbers.Delete(owner.id)
        end if
    end if
    swapped = invalid
    if owner <> invalid then swapped = owner.id
    return { layout: updated, swappedWith: swapped }
end function

' Ids of `channels` sorted by effective number; those without a number keep their place at the end (stable).
function CatalogLayout_sortedByNumber(layout as Object, channels as Object) as Object
    keys = []
    byKey = {}
    i = 0
    for each c in channels
        n = CatalogLayout_effectiveNumber(layout, c)
        if n = invalid then n = 2147483647
        ' Zero padded so the string sort is numeric; the index keeps the sort stable.
        key = Right("0000000000" + Str(n).Trim(), 10) + Right("0000000000" + Str(i).Trim(), 10)
        keys.Push(key)
        byKey[key] = c.id
        i = i + 1
    end for
    keys.Sort()
    out = []
    for each key in keys
        out.Push(byKey[key])
    end for
    return out
end function

' ---- editing (each returns a new layout; the input is not changed) ------------------------------------------------

function CatalogLayout_clone(layout as Object) as Object
    out = CatalogLayout_empty()
    for each kind in ["live", "movies", "series"]
        src = layout[kind]
        dst = out[kind]
        for each k in src.hiddenCategories
            dst.hiddenCategories[k] = true
        end for
        for each k in src.hiddenItems
            dst.hiddenItems[k] = true
        end for
        dst.categoryOrder = CatalogLayout_copyArray(src.categoryOrder)
        for each k in src.itemOrder
            dst.itemOrder[k] = CatalogLayout_copyArray(src.itemOrder[k])
        end for
    end for
    for each k in layout.numbers
        out.numbers[k] = layout.numbers[k]
    end for
    return out
end function

function CatalogLayout_setCategoryHidden(layout as Object, kind as String, id as String, hidden as Boolean) as Object
    out = CatalogLayout_clone(layout)
    if hidden then
        out[kind].hiddenCategories[id] = true
    else
        out[kind].hiddenCategories.Delete(id)
    end if
    return out
end function

function CatalogLayout_setItemsHidden(layout as Object, kind as String, ids as Object, hidden as Boolean) as Object
    out = CatalogLayout_clone(layout)
    for each id in ids
        if hidden then
            out[kind].hiddenItems[id] = true
        else
            out[kind].hiddenItems.Delete(id)
        end if
    end for
    return out
end function

' Hides or shows every item of a category and the category itself with them.
function CatalogLayout_setAllHidden(layout as Object, kind as String, categoryId as String, items as Object, hidden as Boolean) as Object
    return CatalogLayout_setCategoryHidden(CatalogLayout_setItemsHidden(layout, kind, items, hidden), kind, categoryId, hidden)
end function

function CatalogLayout_withCategoryOrder(layout as Object, kind as String, order as Object) as Object
    out = CatalogLayout_clone(layout)
    out[kind].categoryOrder = CatalogLayout_distinct(order)
    return out
end function

function CatalogLayout_withItemOrder(layout as Object, kind as String, categoryId as String, order as Object) as Object
    out = CatalogLayout_clone(layout)
    out[kind].itemOrder[categoryId] = CatalogLayout_distinct(order)
    return out
end function

' Forgets the arrangement of one category (order only), or of the whole section when categoryId is invalid.
function CatalogLayout_resetOrder(layout as Object, kind as String, categoryId as Dynamic) as Object
    out = CatalogLayout_clone(layout)
    if categoryId = invalid then
        out[kind].categoryOrder = []
        out[kind].itemOrder = {}
        out[kind].itemOrder.SetModeCaseSensitive()
    else
        out[kind].itemOrder.Delete(categoryId)
    end if
    return out
end function

' Forgets number overrides for `ids`, or all of them when ids is invalid.
function CatalogLayout_resetNumbers(layout as Object, ids as Dynamic) as Object
    out = CatalogLayout_clone(layout)
    if ids = invalid then
        out.numbers = {}
        out.numbers.SetModeCaseSensitive()
    else
        for each id in ids
            out.numbers.Delete(id)
        end for
    end if
    return out
end function
