package com.jaymospowers.power.nanite.form;

/** Every block state's gaps, worked out once (see SlipRules.gaps; BlockStateSlipMixin keeps them on the state). */
public interface SlipGaps {
	/** The ways right through it its shape leaves an opening (SlipRules.GAP_X, GAP_Y, GAP_Z), the tags aside. */
	int nanotech$gaps();
}
