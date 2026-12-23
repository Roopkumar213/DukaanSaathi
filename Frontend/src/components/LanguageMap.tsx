const locations = [
  [108, 112],
  [109, 89],
  [118, 174],
  [110, 204],
  [92, 176],
  [89, 202],
  [84, 142],
  [58, 116],
  [148, 115],
  [83, 59],
  [137, 139],
];
export function LanguageMap({
  active,
  names,
  onChange,
}: {
  active: number;
  names: string[];
  onChange: (n: number) => void;
}) {
  return (
    <svg
      className="language-map"
      viewBox="0 0 245 240"
      aria-label="Illustrative regional language map of India"
    >
      <defs>
        <pattern
          id="mapdots"
          width="6"
          height="6"
          patternUnits="userSpaceOnUse"
        >
          <circle cx="2" cy="2" r="1.1" fill="#498e7b" />
        </pattern>
      </defs>
      <path
        fill="url(#mapdots)"
        stroke="#77aa91"
        strokeWidth="1.3"
        d="M72 20 86 14 102 25 120 24 111 38 116 52 106 58 119 70 139 79 157 88 176 89 182 76 197 80 215 69 230 79 218 90 207 90 202 108 192 119 183 108 188 93 173 98 163 97 161 117 148 130 143 142 127 153 119 165 120 188 113 201 107 217 100 229 92 216 85 196 79 179 72 154 66 131 59 133 45 121 39 112 54 112 52 105 42 102 53 89 65 87 69 73 79 63 82 50 73 44 78 32 Z"
      />
      {locations.map(([x, y], i) => (
        <g
          key={i}
          role="button"
          tabIndex={0}
          aria-label={names[i]}
          aria-pressed={active === i}
          onClick={() => onChange(i)}
          onKeyDown={(e) => {
            if (e.key === "Enter" || e.key === " ") {
              e.preventDefault();
              onChange(i);
            }
          }}
        >
          <circle cx={x} cy={y} r="9" fill="transparent" />
          <circle
            cx={x}
            cy={y}
            r={active === i ? 6 : 3.4}
            fill={active === i ? "#ca752f" : "#166859"}
          />
        </g>
      ))}
    </svg>
  );
}
