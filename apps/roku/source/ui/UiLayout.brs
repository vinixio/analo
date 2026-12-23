' Pure layout helpers: no SceneGraph calls, so they run in the host test runner.

' Size of a button for a measured label. Grows with the text (large-text friendly), never below the minimums.
function AnaloUi_buttonSize(textWidth as Float, textHeight as Float, tokens as Object) as Object
    b = tokens.button
    w = textWidth + 2 * b.padX
    if w < b.minWidth then w = b.minWidth
    h = textHeight + 2 * b.padY
    if h < b.minHeight then h = b.minHeight
    return { width: w, height: h }
end function

' Left edge that centers an item of itemWidth in a container of containerWidth (never negative).
function AnaloUi_centerX(containerWidth as Float, itemWidth as Float) as Float
    x = (containerWidth - itemWidth) / 2
    if x < 0 then return 0
    return x
end function

' Rectangles that draw a focus treatment as stacked, offset rectangles (outermost first):
' ring (Ivory), gap (background), fill. The ring is a shape, not only a color change.
function AnaloUi_focusRects(w as Float, h as Float, tokens as Object) as Object
    f = tokens.focus
    g = f.ringGap
    r = f.ringWidth
    c = tokens.colors
    return {
        ring: { x: -(g + r), y: -(g + r), width: w + 2 * (g + r), height: h + 2 * (g + r), color: c.focusRing }
        gap: { x: -g, y: -g, width: w + 2 * g, height: h + 2 * g, color: c.background }
        fill: { x: 0, y: 0, width: w, height: h }
    }
end function

' Horizontal scroll offset (0 or negative) that keeps the focused item (itemX, itemWidth) fully visible in a
' viewport of viewWidth, moving as little as possible from currentOffset. The focus ring margin is included.
function AnaloUi_scrollOffset(itemX as Float, itemWidth as Float, viewWidth as Float, currentOffset as Float, margin as Float) as Float
    left = itemX - margin
    right = itemX + itemWidth + margin
    off = currentOffset
    if left + off < 0 then off = -left
    if right + off > viewWidth then off = viewWidth - right
    if off > 0 then off = 0
    return off
end function
