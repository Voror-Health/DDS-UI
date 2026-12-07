// PrimeVue 4 design tokens for the Voror theme (canonical copy: D:\VHP\voror\themes\ui).
//
// Use with Aura:   definePreset(Aura, vororPreset)
// and point PrimeVue at the shared dark class:   options: { darkModeSelector: '.vr-dark' }
//
// The primary palette is built on the hue of the Voror navy (#04466b, step 700). Light mode uses the navy
// itself; dark mode uses the lighter sky steps so controls keep their contrast on the blue-black surfaces.
// Surfaces are slate tinted towards the same blue (light) and a navy-black (dark). The values match the
// --vr-* tokens in voror-theme.css.

export const vororPrimary = {
  50: '#eef6fb',
  100: '#d6eaf6',
  200: '#b0d6ee',
  300: '#7fc0e6',
  400: '#4aa3d6',
  500: '#1f80ba',
  600: '#0b5f8f',
  700: '#04466b',
  800: '#03395a',
  900: '#032c46',
  950: '#021c2d',
}

const lightSurface = {
  0: '#ffffff',
  50: '#f4f7fa',
  100: '#e9eff4',
  200: '#d8e2ea',
  300: '#bccbd7',
  400: '#93a7b8',
  500: '#6a8296',
  600: '#4d6579',
  700: '#384e61',
  800: '#263a4b',
  900: '#172a39',
  950: '#0c1a26',
}

const darkSurface = {
  0: '#ffffff',
  50: '#e6edf3',
  100: '#c5d3de',
  200: '#9fb2c2',
  300: '#7a90a4',
  400: '#5a7084',
  500: '#41566b',
  600: '#2d4357',
  700: '#1e3142',
  800: '#15243a',
  900: '#0e1923',
  950: '#081018',
}

export const vororPreset = {
  semantic: {
    primary: vororPrimary,
    colorScheme: {
      light: {
        surface: lightSurface,
        primary: {
          color: '{primary.700}',
          contrastColor: '#ffffff',
          hoverColor: '{primary.800}',
          activeColor: '{primary.900}',
        },
        highlight: {
          background: '{primary.50}',
          focusBackground: '{primary.100}',
          color: '{primary.800}',
          focusColor: '{primary.900}',
        },
        text: {
          color: '#1b3142',
          hoverColor: '#0c1a26',
          mutedColor: '#5a7083',
          hoverMutedColor: '#384e61',
        },
      },
      dark: {
        surface: darkSurface,
        primary: {
          color: '#5ab4e5',
          contrastColor: '#04121c',
          hoverColor: '#8dcbee',
          activeColor: '#b0d6ee',
        },
        highlight: {
          background: 'rgba(90, 180, 229, 0.16)',
          focusBackground: 'rgba(90, 180, 229, 0.24)',
          color: 'rgba(255, 255, 255, 0.92)',
          focusColor: 'rgba(255, 255, 255, 0.92)',
        },
        text: {
          color: '#dce6ee',
          hoverColor: '#ffffff',
          mutedColor: '#8ea3b5',
          hoverMutedColor: '#c5d3de',
        },
      },
    },
  },
}

export default vororPreset
