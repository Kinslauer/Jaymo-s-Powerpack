package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;

public class AnimalRulesCheck {
	public static void main(String[] args) {
		assert AnimalRules.fits(List.of(), 4);
		assert !AnimalRules.fits(List.of(4), 4);
		assert AnimalRules.fits(List.of(2), 2);
		assert !AnimalRules.fits(List.of(2), 1);
		assert !AnimalRules.fits(List.of(2, 2), 2);
		assert AnimalRules.fits(List.of(1, 1, 1), 1);
		assert !AnimalRules.fits(List.of(1, 1, 1, 1), 1);

		var book = new HashMap<String, Integer>();
		assert AnimalRules.win(book, 5, "giraffe", 2, 0).equals("town");
		assert AnimalRules.win(book, 5, "zebra", 2, 1).equals("trial");
		assert AnimalRules.win(book, 6, "giraffe", 2, 1).equals("trial");
		assert AnimalRules.win(book, 5, "giraffe", 3, 1).equals("trial");
		assert AnimalRules.win(book, 5, "giraffe", 2, 1).equals("realm");
		assert AnimalRules.win(book, 5, "giraffe", 2, 1).equals("trial");
		assert book.get("score/2/giraffe/realm") == 1;
		assert book.get("score/2/giraffe/trial") == 2;

		var region = new HashMap<String, Long>();
		for (int i = 0; i < 20; i++) AnimalRules.pressure(region, "tiger/0/0", 42, 1);
		assert region.get("tiger/0/0") == 50;
		assert AnimalRules.blockedRolls(8) == 7;
		AnimalRules.pressure(region, "tiger/0/1", 42, -2);
		assert region.size() == 1;
		AnimalRules.pressure(region, "tiger/0/0", 42, -2);
		assert region.get("tiger/0/0") == 48;
		assert AnimalRules.blockedRolls(48 - 47) == 0;
		AnimalRules.pressure(region, "tiger/0/1", 48, 1);
		assert !region.containsKey("tiger/0/0");
		System.out.println("Bond limits, championship qualification and wildlife recovery passed");
	}
}
