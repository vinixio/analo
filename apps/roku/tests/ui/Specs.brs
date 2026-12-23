' Pure-helper specs for source/ui (no SceneGraph). Run by tests/run-ui.mjs with --no-sg.

sub Main()
    t = UiTest_new()
    SpecTokens(t)
    SpecLayout(t)
    SpecLocale(t)
    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub

sub SpecTokens(t as Object)
    t.begin("tokens")
    k = AnaloUi_tokens()
    ' The runner compares this line with core/designsystem (AnaloColors.kt, AnaloTheme.kt).
    print "TOKENS " + FormatJson({ colors: k.colors, type: k.type })
    t.eq(1920, k.screen.width, "FHD width")
    t.eq(1080, k.screen.height, "FHD height")
    t.ok(k.safe.x > 0 and k.safe.y > 0, "safe area has margins")
    t.ok(k.safe.x + k.safe.width <= k.screen.width and k.safe.y + k.safe.height <= k.screen.height, "safe area is inside the screen")
    t.eq(k.colors.textPrimary, k.colors.focusRing, "focus ring uses the Ivory role")
    t.ok(k.focus.ringWidth >= 4, "ring is thick enough to see from the sofa")
    t.ok(k.type.metadata.size >= 32, "no essential text below 32 px (16 dp)")
end sub

sub SpecLayout(t as Object)
    t.begin("layout")
    k = AnaloUi_tokens()
    small = AnaloUi_buttonSize(60, 40, k)
    t.eq(k.button.minWidth, small.width, "short text keeps the minimum width")
    t.eq(k.button.minHeight, small.height, "short text keeps the minimum height")
    big = AnaloUi_buttonSize(900, 120, k)
    t.eq(900 + 2 * k.button.padX, big.width, "long text grows the button instead of clipping")
    t.eq(120 + 2 * k.button.padY, big.height, "taller text grows the button instead of clipping")
    t.eq(740, AnaloUi_centerX(1920, 440), "centerX centers an item")
    t.eq(0, AnaloUi_centerX(100, 400), "centerX never goes negative")

    f = AnaloUi_focusRects(300, 90, k)
    t.ok(f.ring.width > f.gap.width and f.gap.width > f.fill.width, "ring, gap and fill nest outward")
    t.eq(300 + 2 * (k.focus.ringGap + k.focus.ringWidth), f.ring.width, "ring width")
    t.eq(-(k.focus.ringGap + k.focus.ringWidth), f.ring.x, "ring starts outside the button")
    t.eq(k.colors.background, f.gap.color, "the gap shows the background so the ring stays visible on an Ivory fill")

    ' Horizontal scrolling keeps the focused item (with its ring) visible.
    t.eq(0, AnaloUi_scrollOffset(0, 200, 1000, 0, 10), "first item needs no scroll")
    t.eq(-310, AnaloUi_scrollOffset(1000, 300, 1000, 0, 10), "item past the right edge scrolls left")
    t.eq(-110, AnaloUi_scrollOffset(120, 200, 1000, -300, 10), "scrolls back right just enough")
    t.eq(-100, AnaloUi_scrollOffset(500, 200, 1000, -100, 10), "an item already visible does not move the view")
end sub

sub SpecLocale(t as Object)
    t.begin("locale")
    t.eq("en_US", AnaloLocale_pick("en_US"), "English locale")
    t.eq("en_US", AnaloLocale_pick("fr_CA"), "unknown locale falls back to English")
    t.eq("es_ES", AnaloLocale_pick("es_MX"), "any Spanish locale picks es_ES")
    t.eq("en_US", AnaloLocale_pick(invalid), "missing locale falls back to English")

    sample = "<TS>" + Chr(10) + "<message>" + Chr(10) + "  <source>k</source>" + Chr(10) + "  <translation>A &amp; B &lt;ok&gt; &quot;q&quot; &apos;s&apos;</translation>" + Chr(10) + "</message>" + Chr(10) + "</TS>"
    p = AnaloLocale_parse(sample)
    t.eq("A & B <ok> " + Chr(34) + "q" + Chr(34) + " 's'", p.k, "XML entities are decoded")

    en = AnaloLocale_load("en_US")
    es = AnaloLocale_load("es_ES")
    t.eq("From yesterday to today.", AnaloLocale_tr(en, "splash_tagline"), "English tagline")
    t.eq("Del ayer al hoy.", AnaloLocale_tr(es, "splash_tagline"), "Spanish tagline")
    t.eq("analo.", AnaloLocale_tr(es, "brand_wordmark"), "wordmark is the same in both")
    t.eq("Atr" + Chr(225) + "s", AnaloLocale_tr(es, "action_back"), "accents survive loading")
    t.eq("no_such_key", AnaloLocale_tr(en, "no_such_key"), "a missing key returns the key")
    t.eq("no_such_key", AnaloLocale_tr(invalid, "no_such_key"), "a missing table returns the key")
    t.eq(en.Count(), es.Count(), "same number of keys in both locales")
end sub
