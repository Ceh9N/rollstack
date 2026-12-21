// 3D view of one roll container. Drag to turn, pinch or scroll to zoom.
// The scene comes from the element's data-scene attribute, in millimetres:
// x from the left, y from the back, z up. Three.js uses y as up, so z and y swap.
import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';

const COLOURS = {
    placed: 0x9aa5b1,
    fragile: 0xe7a9c0,
    target: 0xf59e0b,
    planned: 0x7b8794,
};

export function mount(element) {
    const scene = JSON.parse(element.dataset.scene);
    const canvas = document.createElement('canvas');
    canvas.setAttribute('role', 'img');
    canvas.setAttribute('aria-label', element.dataset.label || 'Roll container in 3D');
    element.prepend(canvas);

    const renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
    renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    const world = new THREE.Scene();
    world.background = new THREE.Color(0xeef2f6); // Matches the canvas colour in app.css.
    world.add(new THREE.HemisphereLight(0xffffff, 0x8899aa, 2.2));
    const sun = new THREE.DirectionalLight(0xffffff, 1.6);
    sun.position.set(800, 2000, 1400);
    world.add(sun);

    const { width: W, depth: D, height: H } = scene;
    // Centre of a box in Three.js coordinates, with the container centred on the origin.
    const centre = (b) => new THREE.Vector3(b.x + b.width / 2 - W / 2, b.z + b.height / 2, b.y + b.depth / 2 - D / 2);

    const shell = new THREE.LineSegments(
        new THREE.EdgesGeometry(new THREE.BoxGeometry(W, H, D)),
        new THREE.LineBasicMaterial({ color: 0x1f2933 }));
    shell.position.set(0, H / 2, 0);
    world.add(shell);
    const floor = new THREE.Mesh(new THREE.PlaneGeometry(W, D), new THREE.MeshStandardMaterial({ color: 0xcbd2d9 }));
    floor.rotation.x = -Math.PI / 2;
    world.add(floor);
    world.add(frontMarker(W, D));

    const planned = [];
    const meshes = [];
    for (const block of scene.blocks) {
        const geometry = new THREE.BoxGeometry(block.width - 4, block.height - 4, block.depth - 4);
        const ghost = block.kind === 'planned';
        const material = new THREE.MeshStandardMaterial({
            color: COLOURS[block.kind] ?? COLOURS.placed,
            transparent: ghost,
            opacity: ghost ? 0.18 : 1,
            depthWrite: !ghost,
            emissive: block.kind === 'target' ? 0x7a4a00 : 0x000000,
        });
        const mesh = new THREE.Mesh(geometry, material);
        mesh.position.copy(centre(block));
        const edges = new THREE.LineSegments(new THREE.EdgesGeometry(geometry),
            new THREE.LineBasicMaterial({ color: block.kind === 'target' ? 0x1f2933 : 0x3e4c59,
                transparent: ghost, opacity: ghost ? 0.35 : 1 }));
        mesh.add(edges);
        world.add(mesh);
        meshes.push(mesh);
        if (ghost) {
            mesh.visible = false;
            planned.push(mesh);
        }
    }

    // Seen from the picker's side, a little to the right and above, framing the whole container.
    const camera = new THREE.PerspectiveCamera(40, 1, 10, 20000);
    const lookAt = new THREE.Vector3(0, H * 0.45, 0);
    const distance = (H * 0.62) / Math.tan(THREE.MathUtils.degToRad(camera.fov / 2));
    // Directions to look from, all toward the centre: the picker's side is +z.
    const VIEWS = {
        reset: new THREE.Vector3(0.45, 0.5, 1),
        front: new THREE.Vector3(0, 0.15, 1),
        side: new THREE.Vector3(1, 0.15, 0),
        top: new THREE.Vector3(0, 1, 0.001),
    };
    const look = (name) => {
        camera.position.copy(lookAt).add(VIEWS[name].clone().normalize().multiplyScalar(distance));
        camera.lookAt(lookAt);
    };
    look('reset');
    const controls = new OrbitControls(camera, canvas);
    controls.target.copy(lookAt);
    controls.enableDamping = !window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    controls.maxPolarAngle = Math.PI / 2;
    controls.minDistance = 600;
    controls.maxDistance = 6000;

    for (const button of element.querySelectorAll('[data-view]')) {
        button.addEventListener('click', () => {
            look(button.dataset.view);
            controls.target.copy(lookAt);
            controls.update();
        });
    }

    const toggle = element.querySelector('[data-show-plan]');
    if (toggle) {
        toggle.hidden = planned.length === 0;
        const input = toggle.querySelector('input');
        const show = () => planned.forEach((mesh) => { mesh.visible = input.checked; });
        input.addEventListener('change', show);
        show(); // Browsers restore the checkbox after a reload.
    }

    const stepper = element.querySelector('[data-stepper]');
    if (stepper) {
        stepThrough(stepper, meshes, scene.blocks);
    }

    const maxHeight = Number(element.dataset.maxHeight || 0.6); // Share of the screen's height.
    const resize = () => {
        const width = element.clientWidth;
        const height = Math.round(Math.min(width * 1.1, window.innerHeight * maxHeight));
        renderer.setSize(width, height, false);
        canvas.style.width = width + 'px';
        canvas.style.height = height + 'px';
        camera.aspect = width / height;
        camera.updateProjectionMatrix();
    };
    new ResizeObserver(resize).observe(element);
    resize();
    renderer.setAnimationLoop(() => {
        controls.update();
        renderer.render(world, camera);
    });
    return true;
}

// A slider that shows the container stacked up to a chosen item, with that item in
// orange. Rows marked data-step-row="n" follow it, and a click on one moves the slider.
function stepThrough(stepper, meshes, blocks) {
    const slider = stepper.querySelector('[data-step-slider]');
    const count = stepper.querySelector('[data-step-count]');
    const caption = stepper.querySelector('[data-step-caption]');
    const rows = [...document.querySelectorAll('[data-step-row]')];
    const highlight = new THREE.MeshStandardMaterial({ color: COLOURS.target, emissive: 0x7a4a00 });
    const original = meshes.map((mesh) => mesh.material);

    const show = () => {
        const shown = Number(slider.value);
        meshes.forEach((mesh, i) => {
            mesh.visible = i < shown;
            mesh.material = i === shown - 1 ? highlight : original[i];
        });
        count.textContent = String(shown);
        caption.textContent = shown === 0 ? 'Empty container' : blocks[shown - 1].label;
        rows.forEach((row) => row.classList.toggle('current', Number(row.dataset.stepRow) === shown));
    };
    const move = (by) => {
        slider.value = String(Math.min(Number(slider.max), Math.max(0, Number(slider.value) + by)));
        show();
    };
    slider.addEventListener('input', show);
    stepper.querySelector('[data-step-prev]').addEventListener('click', () => move(-1));
    stepper.querySelector('[data-step-next]').addEventListener('click', () => move(1));
    rows.forEach((row) => {
        row.tabIndex = 0;
        const select = () => {
            slider.value = row.dataset.stepRow;
            show();
        };
        row.addEventListener('click', select);
        row.addEventListener('keydown', (event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                select();
            }
        });
    });
    show();
}

// An arrow on the floor in front of the container: where the picker stands.
function frontMarker(W, D) {
    const shape = new THREE.Shape();
    shape.moveTo(-90, 0);
    shape.lineTo(90, 0);
    shape.lineTo(0, -120);
    shape.closePath();
    const arrow = new THREE.Mesh(new THREE.ShapeGeometry(shape), new THREE.MeshBasicMaterial({ color: 0x0b6e4f }));
    arrow.rotation.x = -Math.PI / 2;
    arrow.position.set(0, 1, D / 2 + 160);
    return arrow;
}

for (const element of document.querySelectorAll('[data-scene]')) {
    try {
        if (mount(element)) {
            document.querySelectorAll('[data-fallback]').forEach((fallback) => { fallback.hidden = true; });
            element.hidden = false;
        }
    } catch (error) {
        console.error('3D view unavailable, showing the drawings instead', error);
    }
}
