type GenieMascotProps = {
  className?: string;
  size?: number;
};

export function GenieMascot({ className, size = 280 }: GenieMascotProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 320 320"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      role="img"
      aria-label="Twiggy Genie mascot"
    >
      <defs>
        <linearGradient id="bodyG" x1="90" y1="90" x2="250" y2="280" gradientUnits="userSpaceOnUse">
          <stop stopColor="#A78BFA" />
          <stop offset="0.55" stopColor="#7C3AED" />
          <stop offset="1" stopColor="#5B21B6" />
        </linearGradient>
        <linearGradient id="bodyG2" x1="120" y1="120" x2="220" y2="250" gradientUnits="userSpaceOnUse">
          <stop stopColor="#C4B5FD" />
          <stop offset="1" stopColor="#8B5CF6" />
        </linearGradient>
        <linearGradient id="accentG" x1="200" y1="170" x2="290" y2="270" gradientUnits="userSpaceOnUse">
          <stop stopColor="#FB7185" />
          <stop offset="0.5" stopColor="#F97316" />
          <stop offset="1" stopColor="#FBBF24" />
        </linearGradient>
        <linearGradient id="plateG" x1="140" y1="210" x2="260" y2="290" gradientUnits="userSpaceOnUse">
          <stop stopColor="#FFF7ED" />
          <stop offset="1" stopColor="#FED7AA" />
        </linearGradient>
        <linearGradient id="sparkG" x1="0" y1="0" x2="1" y2="1">
          <stop stopColor="#FDE68A" />
          <stop offset="1" stopColor="#FB7185" />
        </linearGradient>
        <filter id="softShadow" x="20" y="30" width="290" height="290" filterUnits="userSpaceOnUse" colorInterpolationFilters="sRGB">
          <feDropShadow dx="0" dy="14" stdDeviation="10" floodColor="#5B21B6" floodOpacity="0.22" />
        </filter>
        <filter id="floatShadow" x="140" y="190" width="170" height="130" filterUnits="userSpaceOnUse" colorInterpolationFilters="sRGB">
          <feDropShadow dx="0" dy="10" stdDeviation="8" floodColor="#7C3AED" floodOpacity="0.18" />
        </filter>
      </defs>

      {/* Ambient blobs */}
      <ellipse cx="160" cy="168" rx="132" ry="124" fill="#F3EEFF" />
      <ellipse cx="120" cy="120" rx="70" ry="60" fill="#EDE4FF" />
      <circle cx="252" cy="96" r="22" fill="url(#sparkG)" fillOpacity="0.75" />
      <circle cx="72" cy="228" r="14" fill="url(#sparkG)" fillOpacity="0.55" />
      <path d="M258 70l6 12 12 6-12 6-6 12-6-12-12-6 12-6 6-12z" fill="#FBBF24" />
      <path d="M66 92l4 8 8 4-8 4-4 8-4-8-8-4 8-4 4-8z" fill="#F9A8D4" />

      {/* Genie body */}
      <g filter="url(#softShadow)">
        <path
          d="M160 62c-35 0-62 24-66 58-2 20 4 36 14 48-16 10-30 28-30 50 0 34 36 54 82 54s82-20 82-54c0-22-14-40-30-50 10-12 16-28 14-48-4-34-31-58-66-58z"
          fill="url(#bodyG)"
        />
        <ellipse cx="160" cy="136" rx="44" ry="46" fill="url(#bodyG2)" fillOpacity="0.55" />
        {/* Face */}
        <ellipse cx="160" cy="128" rx="36" ry="34" fill="#F7F2FF" />
        <path d="M138 120c2-4 6-6 10-6s8 2 10 6" stroke="#3B2A5A" strokeWidth="2.4" strokeLinecap="round" />
        <path d="M162 120c2-4 6-6 10-6s8 2 10 6" stroke="#3B2A5A" strokeWidth="2.4" strokeLinecap="round" />
        <circle cx="146" cy="128" r="4.2" fill="#2D1F45" />
        <circle cx="174" cy="128" r="4.2" fill="#2D1F45" />
        <circle cx="147.8" cy="126.5" r="1.5" fill="white" />
        <circle cx="175.8" cy="126.5" r="1.5" fill="white" />
        <path d="M150 144c6 7 14 7 20 0" stroke="#5B3A7A" strokeWidth="2.4" strokeLinecap="round" />
        <circle cx="136" cy="140" r="4" fill="#F9A8D4" fillOpacity="0.6" />
        <circle cx="184" cy="140" r="4" fill="#F9A8D4" fillOpacity="0.6" />
        {/* Turban / top */}
        <path d="M108 104c8-28 30-44 52-44s44 16 52 44c-10 10-28 18-52 18s-42-8-52-18z" fill="#6D28D9" />
        <path d="M116 98c10-18 26-28 44-28s34 10 44 28c-12 8-28 14-44 14s-32-6-44-14z" fill="#8B5CF6" />
        <circle cx="160" cy="84" r="7" fill="url(#accentG)" />
        <path d="M160 77v14M153 84h14" stroke="#FFF7ED" strokeWidth="1.8" strokeLinecap="round" />
      </g>

      {/* Floating food plate */}
      <g filter="url(#floatShadow)">
        <ellipse cx="228" cy="228" rx="46" ry="14" fill="#C4B5FD" fillOpacity="0.45" />
        <ellipse cx="228" cy="222" rx="44" ry="13" fill="url(#plateG)" />
        <ellipse cx="228" cy="220" rx="36" ry="9" fill="#FFF7ED" />
        <circle cx="216" cy="214" r="7" fill="#FB7185" />
        <circle cx="232" cy="210" r="7" fill="#F97316" />
        <circle cx="244" cy="216" r="6" fill="#84CC16" />
        <path d="M222 206c4-6 10-6 14 0" fill="#4ADE80" />
        <path d="M206 232c10 6 34 6 44 0" stroke="#DDD6FE" strokeWidth="2" strokeLinecap="round" />
      </g>

      {/* Hand wave */}
      <path d="M98 176c-14 4-24 14-24 26 0 4 1 8 4 10" stroke="#C4B5FD" strokeWidth="10" strokeLinecap="round" />
      <path d="M98 176c-14 4-24 14-24 26 0 4 1 8 4 10" stroke="url(#bodyG2)" strokeWidth="7" strokeLinecap="round" />

      {/* Sparkles */}
      <circle cx="270" cy="170" r="5" fill="#FDE68A" />
      <circle cx="286" cy="206" r="3" fill="#F9A8D4" />
      <circle cx="54" cy="170" r="3.5" fill="#C4B5FD" />
    </svg>
  );
}
