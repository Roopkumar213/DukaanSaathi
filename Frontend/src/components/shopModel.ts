import * as T from "three";

// Static groceries share geometry and one draw call per finish.
export function buildShop() {
  const root = new T.Group();
  const cube = new T.BoxGeometry(),
    round = new T.CylinderGeometry(0.5, 0.45, 1, 16),
    ball = new T.SphereGeometry(0.5, 12, 10);
  const batches = new Map<
    string,
    { geo: T.BufferGeometry; color: string; matrices: T.Matrix4[] }
  >();
  function part(
    geo: T.BufferGeometry,
    color: string,
    x: number,
    y: number,
    z: number,
    w: number,
    h: number,
    d: number,
    tilt = 0,
  ) {
    const key = geo.uuid + color;
    if (!batches.has(key)) batches.set(key, { geo, color, matrices: [] });
    const pose = new T.Object3D();
    pose.position.set(x, y, z);
    pose.scale.set(w, h, d);
    pose.rotation.x = tilt;
    pose.updateMatrix();
    batches.get(key)!.matrices.push(pose.matrix);
  }
  const box = part.bind(null, cube),
    jar = part.bind(null, round),
    fruit = part.bind(null, ball);
  const pine = "#bc8858",
    oak = "#885632",
    jade = "#185d51",
    cream = "#f7dfae",
    brass = "#d5a854";
  box("#263c38", 0, 0.04, 0, 5.6, 0.14, 3.3);
  box(cream, 0, 0.18, 0, 5.45, 0.18, 3.15);
  box(jade, 0, 1.54, -1.27, 5.1, 2.72, 0.16);
  for (const x of [-2.48, 2.48]) {
    box(pine, x, 1.62, -0.06, 0.14, 2.94, 2.48);
    box(jade, x, 1.64, 1.13, 0.16, 3.1, 0.16);
  }
  const packs = [
    "#e69541",
    "#dc6549",
    "#82aa75",
    "#e0bb65",
    "#77b1ae",
    "#eee0c1",
  ];
  for (let row = 0; row < 3; row++) {
    const y = 0.7 + row * 0.7;
    box(pine, 0, y, -0.87, 4.82, 0.095, 0.68);
    for (let i = 0; i < 19; i++) {
      const x = -2.19 + 0.242 * i,
        c = packs[(i + row * 3) % packs.length],
        h = 0.28 + (0.16 * ((i + row) % 3)) / 2;
      if ((i + row) % 4 === 0) {
        jar("#b7d7c6", x, y + 0.22, -0.84, 0.19, 0.36, 0.19);
        jar(brass, x, y + 0.42, -0.84, 0.19, 0.055, 0.19);
      } else {
        box(c, x, y + 0.06 + h / 2, -0.83, 0.19, h, 0.22);
        box(cream, x, y + 0.16, -0.706, 0.12, 0.06, 0.012);
      }
    }
  }
  box(oak, 0, 0.69, 0.64, 4.43, 0.84, 0.68);
  box(pine, 0, 1.15, 0.64, 4.57, 0.12, 0.82);
  for (let i = 0; i < 27; i++)
    box(i % 2 ? pine : oak, -2.13 + i * 0.164, 0.69, 1, 0.085, 0.77, 0.04);
  for (let bin = 0; bin < 3; bin++) {
    const x = -1.62 + bin * 0.72;
    box(oak, x, 1.28, 0.68, 0.66, 0.16, 0.54);
    for (let i = 0; i < 9; i++)
      fruit(
        ["#ec9238", "#85ae45", "#c65037"][bin],
        x - 0.19 + (i % 3) * 0.18,
        1.41 + (i === 4 ? 0.09 : 0),
        0.52 + Math.floor(i / 3) * 0.14,
        0.22,
        0.22,
        0.21,
      );
  }
  box("#364748", 1.35, 1.27, 0.68, 0.54, 0.11, 0.39);
  box("#243636", 1.35, 1.48, 0.6, 0.48, 0.35, 0.08, -0.24);
  box("#93dcd1", 1.35, 1.5, 0.66, 0.37, 0.21, 0.025, -0.24);
  jar(brass, 0.68, 1.28, 0.7, 0.39, 0.16, 0.35);
  jar("#bcc2b6", 0.68, 1.4, 0.7, 0.55, 0.07, 0.48);
  for (let i = 0; i < 3; i++) {
    const x = -2.13 + i * 0.58;
    fruit("#c9ae7e", x, 0.56, 1.36, 0.56, 0.64, 0.46);
    jar("#ead29b", x, 0.82, 1.36, 0.45, 0.08, 0.38);
  }
  box(jade, 0, 3.02, -0.02, 5.34, 0.46, 2.83);
  for (let i = 0; i < 18; i++) {
    const x = -2.55 + i * 0.3,
      c = i % 2 ? "#f2dfb6" : "#ca704c";
    box(c, x, 2.78, 1.16, 0.301, 0.075, 0.94, 0.24);
    box(c, x, 2.6, 1.6, 0.301, 0.2, 0.06);
    fruit(c, x, 2.51, 1.6, 0.301, 0.16, 0.07);
  }
  for (let i = 0; i < 2; i++) {
    const x = 2.18 + i * 0.22;
    jar("#ad603f", x, 0.43, 0.98, 0.38, 0.34, 0.36);
    for (let j = 0; j < 7; j++)
      fruit(
        "#518665",
        x + Math.cos(j) * 0.12,
        0.72 + (j % 3) * 0.1,
        0.98 + Math.sin(j) * 0.1,
        0.16,
        0.32,
        0.13,
      );
  }
  // A counter-top scanner and folded milk pouches sit beside the till.
  box("#203e3c", 1.98, 1.38, 0.66, 0.26, 0.32, 0.07, -0.12);
  box(cream, 1.98, 1.39, 0.712, 0.21, 0.25, 0.016, -0.12);
  for (let a = 0; a < 7; a++)
    for (let b = 0; b < 7; b++)
      if ((a * 3 + b * 5 + a * b) % 4 < 2)
        box(
          "#243736",
          1.906 + a * 0.024,
          1.318 + b * 0.024,
          0.733,
          0.024,
          0.024,
          0.01,
        );
  for (let n = 0; n < 3; n++) {
    box("#f5f0d5", -0.08 + n * 0.18, 1.43, 0.59, 0.16, 0.35, 0.15);
    box("#60adba", -0.08 + n * 0.18, 1.38, 0.671, 0.15, 0.08, 0.012);
  }
  const canvas = document.createElement("canvas");
  canvas.width = 1024;
  canvas.height = 128;
  const ctx = canvas.getContext("2d")!;
  ctx.fillStyle = jade;
  ctx.fillRect(0, 0, 1024, 128);
  ctx.fillStyle = "#fff1cc";
  ctx.font = "bold 94px Georgia";
  ctx.textAlign = "center";
  ctx.fillText("DukaanSaathi", 512, 95);
  const texture = new T.CanvasTexture(canvas);
  texture.colorSpace = T.SRGBColorSpace;
  const sign = new T.Mesh(
    new T.PlaneGeometry(4.45, 0.55),
    new T.MeshBasicMaterial({ map: texture }),
  );
  sign.position.set(0, 3.03, 1.405);
  root.add(sign);
  for (const { geo, color, matrices } of batches.values()) {
    const finish =
      color === "#b7d7c6"
        ? new T.MeshPhysicalMaterial({
            color,
            roughness: 0.14,
            transmission: 0.58,
            thickness: 0.12,
            ior: 1.46,
          })
        : new T.MeshStandardMaterial({
            color,
            roughness: 0.65,
            metalness: color === brass ? 0.7 : 0.035,
          });
    const mesh = new T.InstancedMesh(geo, finish, matrices.length);
    matrices.forEach((m, i) => mesh.setMatrixAt(i, m));
    root.add(mesh);
  }
  const gold = new T.MeshStandardMaterial({
    color: brass,
    metalness: 0.62,
    roughness: 0.27,
  });
  for (let i = 0; i < 2; i++) {
    const coin = new T.Mesh(
      new T.CylinderGeometry(0.18, 0.18, 0.045, 32),
      gold,
    );
    coin.position.set(2.56 + i * 0.3, 1.8 + i * 0.35, 1.15);
    coin.rotation.x = 1.22;
    coin.name = "coin";
    root.add(coin);
  }
  const ticket = new T.Mesh(
    new T.PlaneGeometry(0.22, 0.35),
    new T.MeshStandardMaterial({ color: "#fff2df", side: T.DoubleSide }),
  );
  ticket.name = "ticket";
  ticket.position.set(1.68, 1.45, 0.65);
  ticket.rotation.x = -0.28;
  root.add(ticket);
  const bag = new T.Group();
  bag.position.set(2.12, 0.48, 1.48);
  bag.name = "bag";
  const body = new T.Mesh(
    new T.BoxGeometry(0.5, 0.58, 0.27),
    new T.MeshStandardMaterial({ color: "#cc9e67" }),
  );
  bag.add(body);
  const handle = new T.Mesh(new T.TorusGeometry(0.11, 0.016, 6, 18), gold);
  handle.position.y = 0.31;
  bag.add(handle);
  root.add(bag);
  return root;
}
