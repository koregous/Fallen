/**
 * Shared, stateless helpers. Check here before writing something inside a form, and move a helper here as soon as a
 * second form needs it. Nothing in this package may import from {@code form}.
 *
 * <ul>
 * <li>{@link koregous.fallen.lib.Zoom}: the Slowness "zoom in" / root for wind-ups, and its safe removal.</li>
 * <li>{@link koregous.fallen.lib.TimeText}: seconds left and how cooldowns and timers are written.</li>
 * <li>{@link koregous.fallen.lib.Hud}: action bar pieces (timer, charge bar).</li>
 * <li>{@link koregous.fallen.lib.Casters}: "has this wind-up been interrupted?"</li>
 * <li>{@link koregous.fallen.lib.Vectors}: flat facing and push-away directions.</li>
 * <li>{@link koregous.fallen.lib.Shapes}: points on a circle.</li>
 * <li>{@link koregous.fallen.lib.Locations}: snapping a point to the floor.</li>
 * <li>{@link koregous.fallen.lib.Telegraph}: aim point and ground markers.</li>
 * <li>{@link koregous.fallen.lib.Items}: menu and hotbar item building.</li>
 * </ul>
 */
package koregous.fallen.lib;
