/** Decorative only. The catalog name and unit are always displayed as text. */
export function ProductVisual({
  name,
  category = "",
  size = 44,
}: {
  name: string;
  category?: string;
  size?: number;
}) {
  const label = name + " " + category;
  const image = /\b(oil|juice|syrup|beverage|drinks?)\b/i.test(label)
    ? "bottle"
    : /\b(milk|curd|dairy|yogurt)\b/i.test(label)
      ? "dairy"
      : /\b(rice|atta|flour|wheat|grains?|dal|sugar|salt|pulses)\b/i.test(label)
        ? "grain"
        : /\b(fruits?|apple|mango|banana|produce|vegetables?|tomato)\b/i.test(
              label,
            )
          ? "fruit"
          : "navigation/inventory";
  return (
    <img
      className="product-visual"
      loading="lazy"
      decoding="async"
      alt=""
      src={"/" + image + (image.includes("/") ? ".png" : ".webp")}
      width={size}
      height={size}
    />
  );
}
