import type { ReactNode } from 'react'

const Svg = ({ children, fill }: { children: ReactNode; fill?: boolean }) => (
  <svg
    viewBox="0 0 24 24"
    width="1em"
    height="1em"
    fill={fill ? 'currentColor' : 'none'}
    stroke="currentColor"
    strokeWidth={fill ? 0 : 2}
    strokeLinecap="round"
    strokeLinejoin="round"
    aria-hidden
  >
    {children}
  </svg>
)

export const Heart = () => (
  <Svg fill>
    <path d="M12 21s-7.5-4.6-9.6-9.3C.9 8.200 2.700 4.500 6.300 4.500c2 0 3.400 1 4.200 2.300l1.500 2.200 1.500-2.200c.8-1.300 2.200-2.300 4.200-2.300 3.600 0 5.400 3.700 3.900 7.200C19.500 16.400 12 21 12 21z" />
  </Svg>
)

export const Star = () => (
  <Svg fill>
    <path d="M12 2.600l2.900 6 6.500.9-4.700 4.600 1.100 6.500L12 17.500l-5.800 3.100 1.100-6.500L2.600 9.500l6.500-.9z" />
  </Svg>
)

export const Back = () => (
  <Svg>
    <path d="M15 5l-7 7 7 7" />
  </Svg>
)

export const Restart = () => (
  <Svg>
    <path d="M4 12a8 8 0 1 0 2.600-5.900" />
    <path d="M4 4v5h5" />
  </Svg>
)

export const Bulb = () => (
  <Svg>
    <path d="M9 18h6M10 21h4" />
    <path d="M12 3a6 6 0 0 0-3.600 10.800c.6.500 1 1.200 1 2V16h5.200v-.2c0-.8.400-1.500 1-2A6 6 0 0 0 12 3z" />
  </Svg>
)

export const Lock = () => (
  <Svg>
    <rect x="5" y="11" width="14" height="9" rx="2" />
    <path d="M8 11V8a4 4 0 0 1 8 0v3" />
  </Svg>
)

export const Gear = () => (
  <Svg>
    <path d="M9.8 4.9L10.3 2.2L13.7 2.2L14.2 4.9L15.5 5.5L17.7 3.8L20.2 6.3L18.500 8.500L19.1 9.8L21.8 10.3L21.8 13.7L19.1 14.2L18.500 15.500L20.2 17.7L17.7 20.2L15.500 18.500L14.2 19.1L13.7 21.8L10.3 21.8L9.8 19.1L8.500 18.500L6.300 20.2L3.800 17.7L5.500 15.500L4.900 14.2L2.200 13.7L2.200 10.3L4.900 9.800L5.500 8.500L3.800 6.300L6.300 3.800L8.500 5.500z" />
    <circle cx="12" cy="12" r="3.200" />
  </Svg>
)

export const Grid = () => (
  <Svg>
    <rect x="4" y="4" width="6.500" height="6.500" rx="1.500" />
    <rect x="13.500" y="4" width="6.500" height="6.500" rx="1.500" />
    <rect x="4" y="13.500" width="6.500" height="6.500" rx="1.500" />
    <rect x="13.500" y="13.500" width="6.500" height="6.500" rx="1.500" />
  </Svg>
)

export const Picture = () => (
  <Svg>
    <rect x="3.5" y="4.5" width="17" height="15" rx="2.5" />
    <circle cx="9" cy="10" r="1.6" />
    <path d="M4 17l5-4.500 3.500 3 3-2.500 5 4.500" />
  </Svg>
)

export const Calendar = () => (
  <Svg>
    <rect x="4" y="5.500" width="16" height="14.500" rx="2.500" />
    <path d="M4 10h16M8.500 3.500v4M15.500 3.500v4" />
  </Svg>
)

export const Flame = () => (
  <Svg fill>
    <path d="M12.500 2c.6 3.400-2.600 5.200-4.300 7.800C6.900 11.700 6.500 13 6.500 14.500a5.500 5.500 0 0 0 11 0c0-2.300-1.100-4-2.200-5.300-.3 1.500-1 2.400-2 2.900.6-3.500-.2-7.400-.8-10.100z" />
  </Svg>
)

export const ArrowRight = () => (
  <Svg>
    <path d="M5 12h14M13 6l6 6-6 6" />
  </Svg>
)

export const PlayAd = () => (
  <Svg>
    <rect x="3" y="5" width="18" height="14" rx="3" />
    <path d="M10.500 9.500v5l4-2.500z" />
  </Svg>
)

export const Share = () => (
  <Svg>
    <path d="M12 3v12M7.500 7.500L12 3l4.500 4.500" />
    <path d="M5 12.500V19a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6.500" />
  </Svg>
)

/** An open album with a flower: the Picture Album. */
export const Album = () => (
  <Svg>
    <path d="M3 5.500c3-1.300 6-1.300 9 .5 3-1.800 6-1.800 9-.5V19c-3-1.300-6-1.300-9 .5-3-1.800-6-1.800-9-.5z" />
    <path d="M12 6v13.500" />
    <circle cx="7.300" cy="11" r="1.600" />
    <circle cx="16.700" cy="11" r="1.600" />
  </Svg>
)
