' Design tokens for the Roku UI (FHD, 1920x1080). One module, one source of truth for the components.
'
' Colors are the Android tokens (core/designsystem AnaloColors, DESIGN.md "Midnight & Ivory") as 0xRRGGBBAA strings.
' Sizes are the Android dp values at 2x, because a 1080p TV is about 960x540 dp (Assumption: the same visual size
' at viewing distance). Roku has no OS font scale, so the type sizes below are the "normal" TV scale of DESIGN.md.
' Safe area: 96 px horizontal, 54 px vertical (5 percent of FHD; the 5 percent figure is an Assumption to verify
' against the current Roku overscan guidance).

function AnaloUi_tokens() as Object
    return {
        screen: { width: 1920, height: 1080 }
        safe: { x: 96, y: 54, width: 1728, height: 972 }
        colors: {
            background: "0x0B111BFF"
            backgroundGlowPrimary: "0x202E49FF"
            backgroundGlowSecondary: "0x182535FF"
            surface: "0x0E1117FF"
            surfaceElevated: "0x202837FF"
            textPrimary: "0xF5F1E7FF"
            textSecondary: "0xB9C3CDFF"
            textMuted: "0xA4AFBCFF"
            accent: "0xF5F1E7FF"
            onAccent: "0x17202DFF"
            outline: "0x48566AFF"
            focusRing: "0xF5F1E7FF"
            success: "0xA6DBB0FF"
            warning: "0xF2C57CFF"
            error: "0xFFB4ABFF"
            progress: "0xE5383BFF"
        }
        spacing: { xs: 8, s: 16, m: 24, l: 32, xl: 48 }
        type: {
            ' Sizes in px at FHD. Fonts are declared in each component's XML (<Font role="font" ...>) with exactly these
            ' values, because assigning a Font node at run time did not render in brs-node; tests/run-ui.mjs checks that
            ' every XML font matches this table. bold selects font:MediumBoldSystemFont, otherwise font:MediumSystemFont.
            display: { size: 80, bold: true }
            screenTitle: { size: 60, bold: true }
            sectionTitle: { size: 48, bold: true }
            body: { size: 40, bold: false }
            metadata: { size: 32, bold: false }
        }
        focus: { ringWidth: 6, ringGap: 4, outlineWidth: 2 }
        button: { minWidth: 240, padX: 40, padY: 20, minHeight: 88 }
        topBar: { height: 120, gap: 16 }
        timing: { splashSeconds: 1.8 }
    }
end function

