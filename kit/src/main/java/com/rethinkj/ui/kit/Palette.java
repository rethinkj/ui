package com.rethinkj.ui.kit;

import com.rethinkj.ui.Colors;

/**
 * The colors the default themes are made of, named for what they are: a hue and a step, as {@code
 * BLUE_496}. The step is the color's CIELAB lightness L* times ten ({@link
 * com.rethinkj.ui.Colors#lightness}), from 0 for black to 1000 for white, so that two names say how
 * far apart two colors are: text and its background want about 40 steps for 4.5:1 near the middle
 * of the scale, and a dark theme's surfaces lie below 130, a light theme's above 900. What a color
 * is for is named by the tokens of {@link Theme}, whose source shows which tokens share a color
 * and which are made from another.
 *
 * <p>The grays are a little blue, as the themes' surfaces are; every color is opaque, and the
 * themes write translucent ones as one of these at an alpha ({@link
 * com.rethinkj.ui.Colors#alpha(int, float)}). Black and white are {@link
 * com.rethinkj.ui.Colors#BLACK} and {@link com.rethinkj.ui.Colors#WHITE}.
 *
 * <p>Each hue has a fill at about step 490 that white text reads on at 4.5:1 and that stands out
 * 3:1 from a dark theme's surfaces (the base hues of {@link Avatar} and the accents of {@link
 * Theme.Hue} in a dark theme), and a lighter tone at step 700 for lines and outlines on dark
 * surfaces (a {@link Theme.Hue}'s edge there).
 *
 * <p>The palette has no rules of its own: the rules are the themes', which {@code ThemeTest} holds
 * them to. This file is the only one in the kit with color literals.
 */
public final class Palette {

  private Palette() {}

  // Gray
  public static final int GRAY_047 = 0xFF0F1013;
  public static final int GRAY_059 = 0xFF111318;
  public static final int GRAY_063 = 0xFF121419;
  public static final int GRAY_083 = 0xFF17181C;
  public static final int GRAY_084 = 0xFF141824;
  public static final int GRAY_099 = 0xFF1A1B20;
  public static final int GRAY_107 = 0xFF1A1D23;
  public static final int GRAY_108 = 0xFF1B1D22;
  public static final int GRAY_111 = 0xFF1A1E25;
  public static final int GRAY_117 = 0xFF191F2C;
  public static final int GRAY_122 = 0xFF1E2025;
  public static final int GRAY_151 = 0xFF22262F;
  public static final int GRAY_156 = 0xFF232730;
  public static final int GRAY_157 = 0xFF25272D;
  public static final int GRAY_198 = 0xFF2C3038;
  public static final int GRAY_208 = 0xFF2E323D;
  public static final int GRAY_226 = 0xFF33363D;
  public static final int GRAY_240 = 0xFF343945;
  public static final int GRAY_243 = 0xFF343A45;
  public static final int GRAY_265 = 0xFF393F49;
  public static final int GRAY_283 = 0xFF3D434F;
  public static final int GRAY_298 = 0xFF45464C;
  public static final int GRAY_311 = 0xFF464952;
  public static final int GRAY_314 = 0xFF464A54;
  public static final int GRAY_327 = 0xFF4A4D54;
  public static final int GRAY_330 = 0xFF454E60;
  public static final int GRAY_331 = 0xFF484E5C;
  public static final int GRAY_365 = 0xFF505663;
  public static final int GRAY_375 = 0xFF555863;
  public static final int GRAY_386 = 0xFF575B63;
  public static final int GRAY_395 = 0xFF5A5D67;
  public static final int GRAY_407 = 0xFF5C606B;
  public static final int GRAY_414 = 0xFF626070;
  public static final int GRAY_423 = 0xFF60646E;
  public static final int GRAY_425 = 0xFF62646D;
  public static final int GRAY_437 = 0xFF636774;
  public static final int GRAY_451 = 0xFF6B6978;
  public static final int GRAY_477 = 0xFF6E717B;
  public static final int GRAY_501 = 0xFF747780;
  public static final int GRAY_524 = 0xFF757D90;
  public static final int GRAY_547 = 0xFF7F838C;
  public static final int GRAY_552 = 0xFF7D8590;
  public static final int GRAY_568 = 0xFF858892;
  public static final int GRAY_602 = 0xFF8E9199;
  public static final int GRAY_604 = 0xFF8C929C;
  public static final int GRAY_648 = 0xFF9A9DA9;
  public static final int GRAY_655 = 0xFF9C9FA8;
  public static final int GRAY_700 = 0xFFA9ABB2;
  public static final int GRAY_702 = 0xFFA4ACBB;
  public static final int GRAY_747 = 0xFFB4B8C0;
  public static final int GRAY_759 = 0xFFB9BBC1;
  public static final int GRAY_773 = 0xFFBDBFC5;
  public static final int GRAY_797 = 0xFFC0C6D1;
  public static final int GRAY_805 = 0xFFC4C8CF;
  public static final int GRAY_811 = 0xFFC3CAD5;
  public static final int GRAY_833 = 0xFFCBD0D9;
  public static final int GRAY_844 = 0xFFCFD3DA;
  public static final int GRAY_853 = 0xFFD3D5DB;
  public static final int GRAY_869 = 0xFFD5DAE2;
  public static final int GRAY_873 = 0xFFD6DBE4;
  public static final int GRAY_883 = 0xFFDADEE4;
  public static final int GRAY_912 = 0xFFE3E6EB;
  public static final int GRAY_915 = 0xFFE3E7ED;
  public static final int GRAY_916 = 0xFFE6E7EA;
  public static final int GRAY_927 = 0xFFE8EAEF;
  public static final int GRAY_948 = 0xFFEEF0F5;
  public static final int GRAY_951 = 0xFFEEF1F6;
  public static final int GRAY_954 = 0xFFEFF2F8;
  public static final int GRAY_960 = 0xFFF0F4F9;
  public static final int GRAY_968 = 0xFFF4F6F8;
  public static final int GRAY_972 = 0xFFF5F7FB;
  public static final int GRAY_975 = 0xFFF6F8FB;
  public static final int GRAY_993 = 0xFFFDFDFE;

  // Slate
  public static final int SLATE_386 = 0xFF515C6A;
  public static final int SLATE_797 = 0xFFBFC6D1;

  // Blue
  public static final int BLUE_140 = 0xFF162439;
  public static final int BLUE_180 = 0xFF1C2B4D;
  public static final int BLUE_190 = 0xFF222E46;
  public static final int BLUE_202 = 0xFF1C3057;
  public static final int BLUE_335 = 0xFF2048A8;
  public static final int BLUE_366 = 0xFF1F4FB8;
  public static final int BLUE_391 = 0xFF2755C0;
  public static final int BLUE_403 = 0xFF2557C9;
  public static final int BLUE_430 = 0xFF2F5ED0;
  public static final int BLUE_447 = 0xFF2E62D9;
  public static final int BLUE_469 = 0xFF3768DD;
  public static final int BLUE_490 = 0xFF3578B6;
  public static final int BLUE_496 = 0xFF3D6FE6;
  public static final int BLUE_619 = 0xFF6694F0;
  public static final int BLUE_694 = 0xFF86A8F8;
  public static final int BLUE_743 = 0xFF91B7FF;
  public static final int BLUE_782 = 0xFFA9C1FA;
  public static final int BLUE_918 = 0xFFDFE8FB;
  public static final int BLUE_926 = 0xFFDEEBFF;
  public static final int BLUE_940 = 0xFFE6EEFF;

  // Violet
  public static final int VIOLET_362 = 0xFF6A28CF;
  public static final int VIOLET_389 = 0xFF5E5390;
  public static final int VIOLET_438 = 0xFF6A5BB0;
  public static final int VIOLET_474 = 0xFF7A5AD6;
  public static final int VIOLET_478 = 0xFF765FD1;
  public static final int VIOLET_616 = 0xFF9A86EC;
  public static final int VIOLET_700 = 0xFFACA1F4;
  public static final int VIOLET_782 = 0xFFD2B4FF;

  // Purple
  public static final int PURPLE_490 = 0xFFAF45C9;
  public static final int PURPLE_702 = 0xFFD991EB;

  // Pink
  public static final int PINK_488 = 0xFFC2448A;
  public static final int PINK_491 = 0xFFC84182;
  public static final int PINK_608 = 0xFFDB6FA3;
  public static final int PINK_702 = 0xFFEF8EB5;

  // Red
  public static final int RED_345 = 0xFF9E1E14;
  public static final int RED_370 = 0xFF7A4A4C;
  public static final int RED_377 = 0xFFAC2116;
  public static final int RED_395 = 0xFFB42318;
  public static final int RED_436 = 0xFFC42B1C;
  public static final int RED_444 = 0xFF9A5650;
  public static final int RED_457 = 0xFFC6373A;
  public static final int RED_485 = 0xFFC8483B;
  public static final int RED_493 = 0xFFCA4949;
  public static final int RED_649 = 0xFFF2797A;
  public static final int RED_702 = 0xFFF0928C;
  public static final int RED_803 = 0xFFFAB6B6;

  // Orange
  public static final int ORANGE_380 = 0xFF95400C;
  public static final int ORANGE_488 = 0xFFA86331;
  public static final int ORANGE_522 = 0xFFC2621F;
  public static final int ORANGE_621 = 0xFFD9803F;
  public static final int ORANGE_702 = 0xFFD4A17F;
  public static final int ORANGE_806 = 0xFFF5BD8C;

  // Amber
  public static final int AMBER_323 = 0xFF5C4A12;
  public static final int AMBER_327 = 0xFF694600;
  public static final int AMBER_384 = 0xFF7A5300;
  public static final int AMBER_467 = 0xFF8A6A1F;
  public static final int AMBER_491 = 0xFF887328;
  public static final int AMBER_622 = 0xFFC98A00;
  public static final int AMBER_701 = 0xFFB9AB7A;
  public static final int AMBER_720 = 0xFFE8A33A;
  public static final int AMBER_735 = 0xFFE9A92F;
  public static final int AMBER_745 = 0xFFE0B04C;
  public static final int AMBER_768 = 0xFFF2B300;
  public static final int AMBER_835 = 0xFFF0CC7A;

  // Green
  public static final int GREEN_333 = 0xFF135A31;
  public static final int GREEN_378 = 0xFF1A6633;
  public static final int GREEN_389 = 0xFF17693A;
  public static final int GREEN_452 = 0xFF1F7A47;
  public static final int GREEN_492 = 0xFF278636;
  public static final int GREEN_518 = 0xFF4E8A2E;
  public static final int GREEN_648 = 0xFF74AC4C;
  public static final int GREEN_702 = 0xFF7DBA81;
  public static final int GREEN_735 = 0xFF5CC98A;
  public static final int GREEN_823 = 0xFFA6DB94;
  public static final int GREEN_826 = 0xFF86E0AB;

  // Teal
  public static final int TEAL_431 = 0xFF3F6E69;
  public static final int TEAL_480 = 0xFF3F7C76;
  public static final int TEAL_490 = 0xFF268272;
  public static final int TEAL_512 = 0xFF008A76;
  public static final int TEAL_616 = 0xFF2FA690;
  public static final int TEAL_700 = 0xFF7EB6A9;

  // Cyan
  public static final int CYAN_363 = 0xFF0A5D75;
  public static final int CYAN_843 = 0xFF9ADCF5;

  // Coordinated colors of the window presets, in dark and light pairs.
  record Scheme(
      int window,
      int panel,
      int band,
      int text,
      int muted,
      int line,
      int input,
      int button,
      int edge,
      int selection,
      int raised,
      int keyword) {}

  static final Scheme GRAPHITE_DARK = new Scheme(
      0xFF151619,
      0xFF202125,
      0xFF28292E,
      0xFFF3F3F4,
      0xFFB0B2BD,
      0xFF35363D,
      0xFF191A1E,
      0xFFE1E3EB,
      0xFFC8CDDC,
      0xFF383B45,
      0xFF23252A,
      0xFFB8C8EB);

  static final Scheme GRAPHITE_LIGHT = new Scheme(
      0xFFE8E9ED,
      Colors.WHITE,
      0xFFF3F4F7,
      0xFF1C1D22,
      0xFF585D6D,
      0xFFDFE1E8,
      0xFFF9F9FB,
      0xFF30323B,
      0xFF44495D,
      0xFFD0D4DF,
      0xFFF6F7FA,
      0xFF394F7D);

  static final Scheme COBALT_DARK = new Scheme(
      0xFF101B30,
      0xFF191F2B,
      0xFF1F2838,
      0xFFEBF1FC,
      0xFFA8B8D3,
      0xFF2C374B,
      0xFF131927,
      0xFF3264D9,
      0xFF77AAFF,
      0xFF203F73,
      0xFF1C2A43,
      0xFF8BB9FF);

  static final Scheme COBALT_LIGHT = new Scheme(
      0xFFE2EBFA,
      Colors.WHITE,
      0xFFEEF3FB,
      0xFF14213D,
      0xFF4C5F80,
      0xFFD8E1F2,
      0xFFF7F9FE,
      0xFF2358CE,
      0xFF245BD6,
      0xFFC4D7FA,
      0xFFF6FAFF,
      0xFF2451B6);

  static final Scheme MIDNIGHT_GOLD_DARK = new Scheme(
      0xFF101219,
      0xFF1A1D25,
      0xFF242832,
      0xFFF8F5EC,
      0xFFB1B4C1,
      0xFF303440,
      0xFF13161D,
      0xFFF5C35B,
      0xFFFFCE70,
      0xFF483A23,
      0xFF20242D,
      0xFFF5CB82);

  static final Scheme MIDNIGHT_GOLD_LIGHT = new Scheme(
      0xFFEDEBE6,
      Colors.WHITE,
      0xFFF7F6F2,
      0xFF252535,
      0xFF626370,
      0xFFE3E1DD,
      0xFFFAF9F6,
      0xFF825205,
      0xFF855400,
      0xFFF7DFA9,
      0xFFFFFDF9,
      0xFF85520A);

  static final Scheme IRIS_DARK = new Scheme(
      0xFF211D35,
      0xFF221F2C,
      0xFF2B283A,
      0xFFF0EDFE,
      0xFFBDB5D6,
      0xFF393449,
      0xFF191724,
      0xFF7350D0,
      0xFFB6A0FF,
      0xFF433763,
      0xFF302A49,
      0xFFC3ABFF);

  static final Scheme IRIS_LIGHT = new Scheme(
      0xFFECE7FA,
      Colors.WHITE,
      0xFFF4F1FC,
      0xFF29203B,
      0xFF645B78,
      0xFFE3DEF0,
      0xFFFAF9FE,
      0xFF6944C2,
      0xFF653BBE,
      0xFFD9CBF5,
      0xFFF9F7FF,
      0xFF6442B3);

  static final Scheme COPPER_DARK = new Scheme(
      0xFF291F1B,
      0xFF232120,
      0xFF2F2A28,
      0xFFF6EFE8,
      0xFFC3B4AC,
      0xFF3B3431,
      0xFF1D1A19,
      0xFFB54A21,
      0xFFF79F65,
      0xFF513326,
      0xFF3A2C25,
      0xFFF5B686);

  static final Scheme COPPER_LIGHT = new Scheme(
      0xFFF1E6D8,
      0xFFFFFDF9,
      0xFFF8F1E8,
      0xFF38291F,
      0xFF705E53,
      0xFFE8DCD1,
      0xFFFCF8F3,
      0xFFA8431E,
      0xFFA74620,
      0xFFEBD0BB,
      0xFFFDF8F2,
      0xFF983B15);

  static final Scheme CHERRY_DARK = new Scheme(
      0xFF301827,
      0xFF241E26,
      0xFF30242F,
      0xFFFBEFF6,
      0xFFC7AFBD,
      0xFF40303E,
      0xFF1D171F,
      0xFFBD355A,
      0xFFFF8FA9,
      0xFF5E2A40,
      0xFF452335,
      0xFFFFA4B7);

  static final Scheme CHERRY_LIGHT = new Scheme(
      0xFFF6E4EA,
      Colors.WHITE,
      0xFFFCF1F4,
      0xFF351C29,
      0xFF79566A,
      0xFFEED9E3,
      0xFFFFF9FA,
      0xFFAE214A,
      0xFFB22550,
      0xFFF5C7D6,
      0xFFFFF7FA,
      0xFFA1224C);
}
