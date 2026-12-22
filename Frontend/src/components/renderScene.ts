import * as T from "three";
import { workflowModel } from "./workflowModel";
import { buildShop } from "./shopModel";

export function mountScene(
  canvas: HTMLCanvasElement,
  orb: boolean,
  level: () => number,
  status: () => string,
  workflow?: number,
) {
  const renderer = new T.WebGLRenderer({
    canvas,
    alpha: true,
    antialias: true,
    powerPreference: "low-power",
  });
  renderer.setPixelRatio(
    Math.min(devicePixelRatio, innerWidth < 600 ? 1.25 : 1.7),
  );
  renderer.toneMapping = T.ACESFilmicToneMapping;
  const scene = new T.Scene(),
    camera = new T.PerspectiveCamera(32, 1, 0.1, 100);
  scene.add(new T.HemisphereLight("#fff2cc", "#698e89", 2.25));
  const sun = new T.DirectionalLight("#fff1c5", 3);
  sun.position.set(-3, 7, 5);
  scene.add(sun);
  const uniforms = {
    time: { value: 0 },
    energy: { value: 0 },
    tint: { value: new T.Color("#27dcb1") },
  };
  const orbMaterial = new T.ShaderMaterial({
    uniforms,
    vertexShader: `
    varying vec3 n; varying vec3 p; uniform float time,energy;
    void main(){p=position;float wave=sin(p.y*8.+time)*cos(p.x*6.-time*.7);
      vec3 pos=position+normal*wave*(.024+.15*energy);n=normalize(normalMatrix*normal);
      gl_Position=projectionMatrix*modelViewMatrix*vec4(pos,1.);}`,
    fragmentShader: `varying vec3 n;varying vec3 p;uniform float time;uniform vec3 tint;
    void main(){float edge=pow(1.-abs(n.z),2.);float wave=.5+.5*sin(p.y*14.+sin(p.x*9.+time)*2.+time);
    float shine=pow(max(0.,dot(normalize(n),normalize(vec3(-.4,.7,.6)))),12.);
    vec3 c=mix(vec3(.012,.08,.065),tint,.16+wave*.48)+edge*vec3(.52,.74,.66)+shine*vec3(.89,.94,.92);
    gl_FragColor=vec4(c,1.);}`,
  });
  const object = orb
    ? new T.Mesh(new T.TorusKnotGeometry(.72,.18,240,24,2,3), orbMaterial)
    : workflow !== undefined
      ? workflowModel(workflow)
      : buildShop();
  scene.add(object);
  // A small procedural HDR panorama supplies softbox and warm window reflections.
  let environment: T.DataTexture | undefined;
  if (!orb) {
    const width = 64,
      height = 32,
      pixels = new Float32Array(width * height * 4);
    for (let y = 0; y < height; y++)
      for (let x = 0; x < width; x++) {
        const u = x / width,
          v = y / height,
          light =
            Math.exp(-((u - 0.32) ** 2 / 0.005 + (v - 0.65) ** 2 / 0.02)) * 5,
          offset = (y * width + x) * 4;
        pixels.set(
          [
            0.3 + v * 0.5 + light,
            0.36 + v * 0.48 + light * 0.86,
            0.34 + v * 0.4 + light * 0.63,
            1,
          ],
          offset,
        );
      }
    environment = new T.DataTexture(
      pixels,
      width,
      height,
      T.RGBAFormat,
      T.FloatType,
    );
    environment.mapping = T.EquirectangularReflectionMapping;
    environment.needsUpdate = true;
    scene.environment = environment;
  } else {
    const positions = new Float32Array(96 * 3);
    for (let i = 0; i < 96; i++) {
      const a = i * 2.39996,
        b = Math.acos(1 - (2 * (i + 0.5)) / 96),
        r = 1.21 + 0.12 * Math.sin(i);
      positions.set(
        [
          r * Math.sin(b) * Math.cos(a),
          r * Math.cos(b),
          r * Math.sin(b) * Math.sin(a),
        ],
        i * 3,
      );
    }
    const geometry = new T.BufferGeometry();
    geometry.setAttribute("position", new T.BufferAttribute(positions, 3));
    const stars = new T.Points(
      geometry,
      new T.PointsMaterial({
        color: "#73eddb",
        size: 0.023,
        transparent: true,
        opacity: 0.72,
      }),
    );
    stars.name = "particles";
    object.add(stars);
  }
  let target = -0.24,
    angle = target,
    visible = true,
    frame = 0,
    time = 0,
    last = 0;
  const reduced = matchMedia("(prefers-reduced-motion: reduce)");
  function draw(now: number) {
    const dt = Math.min(0.05, (now - last) / 1000);
    last = now;
    if (!reduced.matches) time += dt;

    angle += (target - angle) * (reduced.matches ? 1 : 0.09);
    object.rotation.y = angle + Math.sin(time * 0.48) * 0.025;
    uniforms.time.value = time;
    uniforms.energy.value = Math.min(1, level() * 5);
    uniforms.tint.value.set(
      status() === "ERROR"
        ? "#f09d55"
        : status() === "PROCESSING"
          ? "#64c4fb"
          : "#27dcb1",
    );
    if (orb) {
      const activity = status();
      const amplitude =
        activity === "SUCCESS"
          ? 0.055
          : activity === "PROCESSING"
            ? 0.028
            : 0.012;
      object.scale.setScalar(
        1 + amplitude * Math.sin(time * (activity === "SUCCESS" ? 3 : 1.2)),
      );
    }
    for (const prop of object.children) {
      if (prop.name === "particles") {
        prop.rotation.y = time * (status() === "PROCESSING" ? 0.64 : 0.15);
        prop.scale.setScalar(
          (status() === "PROCESSING" ? 0.9 : 1) + uniforms.energy.value * 0.1,
        );
      }
      if (prop.name === "coin") prop.rotation.z = time * 0.5 + prop.position.x;
      if (prop.name === "ticket")
        prop.position.y = 1.47 + 0.08 * Math.sin(time * 0.9);
      if (prop.name === "packet") {
        const phase = time * 0.8 + prop.userData.index * 0.5;
        prop.position.y =
          prop.userData.rest +
          (workflow === 0
            ? 0.42 * Math.pow(Math.max(0, Math.sin(phase)), 4)
            : 0);
        if (workflow === 1) prop.rotation.y = 0.14 * Math.sin(phase);
      }
      if (prop.name === "bag") prop.rotation.z = angle * 0.11;
    }
    renderer.render(scene, camera);
  }
  function tick(now: number) {
    draw(now);
    frame = requestAnimationFrame(tick);
  }
  function resume() {
    cancelAnimationFrame(frame);
    if (visible && !document.hidden) {
      draw(performance.now());
      if (!reduced.matches) frame = requestAnimationFrame(tick);
    }
  }
  function resize() {
    const w = canvas.clientWidth,
      h = canvas.clientHeight;
    if (!w || !h) return;
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    const distance = orb
      ? 4.8
      : workflow !== undefined
        ? Math.max(5.2, 6.8 / camera.aspect)
        : Math.max(8.6, 10.8 / camera.aspect);
    camera.position.set(0, orb ? 0.1 : 1.65 + distance * 0.36, distance);
    camera.lookAt(0, orb ? 0 : 1.55, 0);
    camera.updateProjectionMatrix();
    resume();
  }
  function point(e: PointerEvent) {
    if (orb || (e.pointerType === "touch" && !e.buttons)) return;
    const r = canvas.getBoundingClientRect();
    target = (0.5 - (e.clientX - r.left) / r.width) * 1.5;
    if (reduced.matches) resume();
  }
  function keys(e: KeyboardEvent) {
    if (["ArrowLeft", "ArrowRight"].includes(e.key)) {
      e.preventDefault();
      target += e.key === "ArrowLeft" ? -0.25 : 0.25;
      if (reduced.matches) resume();
    }
  }
  const observer = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting;
    resume();
  });
  observer.observe(canvas);
  const size = new ResizeObserver(resize);
  size.observe(canvas);
  resize();
  canvas.addEventListener("pointermove", point);
  canvas.addEventListener("keydown", keys);
  document.addEventListener("visibilitychange", resume);
  reduced.addEventListener("change", resume);
  return () => {
    cancelAnimationFrame(frame);
    size.disconnect();
    observer.disconnect();
    canvas.removeEventListener("pointermove", point);
    canvas.removeEventListener("keydown", keys);
    document.removeEventListener("visibilitychange", resume);
    reduced.removeEventListener("change", resume);
    const geometries = new Set<T.BufferGeometry>(),
      materials = new Set<T.Material>();
    scene.traverse((node) => {
      if (node instanceof T.Mesh || node instanceof T.Points) {
        geometries.add(node.geometry);
        materials.add(node.material);
        if (node instanceof T.InstancedMesh) node.dispose();
      }
    });
    geometries.forEach((g) => g.dispose());
    materials.forEach((m) => {
      if (m instanceof T.MeshBasicMaterial) m.map?.dispose();
      m.dispose();
    });
    orbMaterial.dispose();
    environment?.dispose();
    renderer.dispose();
  };
}
