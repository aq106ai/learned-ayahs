// Right-click, or press and hold where there is no mouse: one way to ask for a menu.

const HOLD_MS = 500;
/** A finger that has moved this far is scrolling or swiping, however slowly. */
const SLOP = 6;

/**
 * `held(at)` is called with the pointer's place for a mouse, and with null for a finger, which would cover what
 * comes up there. `allowed(target)`: false leaves the browser's own menu. iOS has no contextmenu event for a
 * finger, so a hold is timed here; where there is one, whichever comes first counts.
 */
export function onHold(el, { allowed, held }) {
  let press = null;
  let touch = false;
  const drop = () => { clearTimeout(press?.timer); press = null; };

  function heldByFinger() {
    drop();
    // The finger is still down: letting go of it is not a click on what has come up, nor beside it.
    const swallow = (e) => { e.preventDefault(); e.stopPropagation(); };
    window.addEventListener('click', swallow, { capture: true, once: true });
    window.addEventListener('pointerdown', () => window.removeEventListener('click', swallow, true), { capture: true, once: true });
    held(null);
  }

  el.addEventListener('pointerdown', (e) => {
    drop();
    touch = e.pointerType !== 'mouse';
    if (!touch || !e.isPrimary || !allowed(e.target)) return;
    press = { id: e.pointerId, x: e.clientX, y: e.clientY, timer: setTimeout(heldByFinger, HOLD_MS) };
  });
  el.addEventListener('pointermove', (e) => {
    if (press && e.pointerId === press.id && Math.hypot(e.clientX - press.x, e.clientY - press.y) > SLOP) drop();
  });
  for (const over of ['pointerup', 'pointercancel']) el.addEventListener(over, drop);
  el.addEventListener('contextmenu', (e) => {
    if (!allowed(e.target)) return;
    e.preventDefault();
    if (!touch) held({ x: e.clientX, y: e.clientY });
    else if (press) heldByFinger();
  });
  return { drop };
}
