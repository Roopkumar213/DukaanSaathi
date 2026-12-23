import * as T from "three";
export function workflowModel(index: number) {
  const group = new T.Group();
  function box(
    color: string,
    x: number,
    y: number,
    z: number,
    w: number,
    h: number,
    d: number,
  ) {
    const mesh = new T.Mesh(
      new T.BoxGeometry(w, h, d),
      new T.MeshStandardMaterial({ color, roughness: 0.58 }),
    );
    mesh.position.set(x, y, z);
    group.add(mesh);
    return mesh;
  }
  const wood = "#b78559",
    teal = "#087c70",
    cream = "#f2e5c9",
    gold = "#d99d41";
  if (index < 2) {
    if (index === 0) {
      box(teal, 0, 0.5, 0, 2.8, 0.16, 1.3);
      for (let i = 0; i < 12; i++) {
        for (const z of [-0.65, 0.65])
          box(teal, -1.35 + i * 0.245, 0.85, z, 0.08, 0.72, 0.08);
      }
      for (const z of [-0.65, 0.65]) box(teal, 0, 1.2, z, 2.88, 0.1, 0.1);
    } else {
      for (const y of [0.45, 1.49]) box(wood, 0, y, 0, 3.7, 0.12, 1);
      for (const x of [-1.8, 1.8]) box(wood, x, 1.27, 0, 0.13, 1.9, 1);
    }
    for (let i = 0; i < (index === 0 ? 4 : 12); i++) {
      const x = index === 0 ? -0.9 + i * 0.6 : -1.48 + (i % 6) * 0.59,
        y = index === 0 ? 1.16 : 0.85 + Math.floor(i / 6) * 1.04;
      const pkg = box(
        [teal, gold, "#c56c52", cream][i % 4],
        x,
        y,
        0,
        0.42,
        0.66,
        0.38,
      );
      pkg.name = "packet";
      pkg.userData.rest = y;
      pkg.userData.index = i;
      const label = new T.Mesh(
        new T.BoxGeometry(0.32, 0.14, 0.015),
        new T.MeshStandardMaterial({ color: cream }),
      );
      label.position.set(0, 0.07, 0.197);
      pkg.add(label);
    }
  } else if (index === 2) {
    box(teal, 0, 0.7, 0, 3.15, 0.17, 1.95);
    for (const side of [-1, 1]) {
      const page = box(cream, side * 0.76, 0.84, 0, 1.48, 0.13, 1.82);
      page.rotation.z = side * -0.06;
      for (let i = 0; i < 6; i++) {
        const line = box(
          "#839d91",
          side * 0.76,
          0.94,
          -0.65 + i * 0.24,
          1.15,
          0.014,
          0.02,
        );
        line.rotation.z = page.rotation.z;
      }
    }
  } else {
    box("#172c33", 0, 1.43, 0, 1.33, 2.48, 0.18);
    box(cream, 0, 1.45, 0.105, 1.17, 2.18, 0.03);
    for (let i = 0; i < 11; i++)
      for (let j = 0; j < 11; j++) {
        if ((i * 13 + j * 17 + i * j) % 7 < 3)
          box(
            teal,
            (i - 5) * 0.082,
            1.6 + (j - 5) * 0.082,
            0.14,
            0.081,
            0.081,
            0.018,
          );
      }
    box(teal, 0, 0.69, 0.14, 0.65, 0.08, 0.02);
    for (let i = 0; i < 3; i++) {
      const coin = new T.Mesh(
        new T.CylinderGeometry(0.2, 0.2, 0.045, 24),
        new T.MeshStandardMaterial({
          color: gold,
          metalness: 0.65,
          roughness: 0.26,
        }),
      );
      coin.position.set(0.97 + i * 0.29, 1.0 + i * 0.26, 0.28);
      coin.rotation.x = 1.1;
      coin.name = "coin";
      group.add(coin);
    }
  }
  return group;
}
