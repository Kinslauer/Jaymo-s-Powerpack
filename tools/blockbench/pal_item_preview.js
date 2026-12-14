/*
 * Blockbench plugin: shows right_item and left_item turning the way Player Animation Library turns the held item in game.
 *
 * Load it once in Blockbench (File > Plugins > Load Plugin from File, pick this file); it stays loaded. Use it with
 * art/player_swings/player_swings.bbmodel (tools/blockbench/player_swings.py), whose bones are PAL's.
 *
 * Why: every other bone of PAL's previews right in Blockbench as it is, but the item doesn't. PAL turns the item after
 * vanilla's hand turns (ItemInHandLayer: X -90, Y 180), about the held item's own axes, in its own order:
 * Z by -y, then Y by -z, then X by -x (ItemInHandLayerMixin.changeItemRotationAndScale, PAL 1.2.8). A Blockbench bone
 * turns Z, Y, X by its own three values, so no rest pose can make the two agree; this plugin replaces the item bones'
 * turn with PAL's. Only the preview changes: keyframes, the file and its export are untouched. The item's position is
 * already right without it (PAL moves the item in the arm's frame, before vanilla's turns, as Blockbench does).
 *
 * Checked against the game's maths by tools/blockbench/player_swings.py --check.
 */
(function () {
	const ITEM_BONES = new Set(['right_item', 'left_item']);
	let original = null;

	// vanilla's hand turn, in Blockbench's axes (the game's model has Y down and its right on -X: X and Y turn the other way)
	function handFrame() {
		return new THREE.Quaternion().setFromEuler(new THREE.Euler(Math.PI / 2, Math.PI, 0, 'XYZ'));
	}

	/**
	 * PAL's item turn for Blockbench's values of a keyframe (Blockbench holds a file's (x, y, z) as (-x, -y, z)), as a turn
	 * of the bone in its parent's (the arm's) frame.
	 */
	function palItemTurn(v, t) {
		const d = Math.PI / 180 * t;
		// in the item's frame, PAL's Z(-y) Y(-z) X(-x) of the file's values, seen in Blockbench's axes
		const own = new THREE.Quaternion().setFromEuler(new THREE.Euler(-v[0] * d, v[2] * d, v[1] * d, 'ZYX'));
		const hand = handFrame();
		return hand.clone().multiply(own).multiply(hand.invert());
	}

	BBPlugin.register('pal_item_preview', {
		title: 'PAL Item Preview',
		author: "Jaymo's Powers",
		icon: 'colorize',
		description: "Previews right_item / left_item as Player Animation Library turns the held item in game.",
		version: '1.0.0',
		variant: 'both',
		onload() {
			original = BoneAnimator.prototype.displayRotation;
			BoneAnimator.prototype.displayRotation = function (arr, multiplier = 1) {
				if (!arr || arr.length !== 3 || !ITEM_BONES.has(this.name)) return original.call(this, arr, multiplier);
				const mesh = this.group.mesh;
				if (this.animation.override && mesh.fix_rotation) mesh.rotation.copy(mesh.fix_rotation);
				mesh.quaternion.multiply(palItemTurn(arr, multiplier));
				return this;
			};
			window.palItemTurn = palItemTurn;
		},
		onunload() {
			if (original) BoneAnimator.prototype.displayRotation = original;
			delete window.palItemTurn;
		}
	});
})();
