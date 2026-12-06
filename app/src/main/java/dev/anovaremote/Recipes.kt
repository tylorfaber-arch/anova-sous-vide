package dev.anovaremote

data class Recipe(
    val name: String,
    val category: String,
    val tempF: Double,
    val minutes: Int,
    val timeRange: String,
    val summary: String,
    val ingredients: List<String>,
    val steps: List<String>,
) {
    fun asPreset() = Preset(name, timeRange, tempF, minutes)
}

val CATEGORIES = listOf("All", "Beef", "Poultry", "Pork", "Seafood", "Eggs", "Vegetables", "Desserts")

private const val SEAL = "Season, then seal in a zip-top bag using the water-displacement method (lower the open bag into the water so the pressure pushes the air out, then seal) or a vacuum sealer."
private const val PREHEAT = "Clip the cooker to a pot of water and start the cook. Wait for the \"water is ready\" alert."
private const val SEAR = "Pat completely dry with paper towels, then sear in a ripping-hot cast iron pan with a little oil, 45–60 seconds per side."

val RECIPES = listOf(
    // ---------------------------------------------------------------- beef
    Recipe(
        "Perfect Ribeye", "Beef", 131.0, 90, "1–4 h",
        "Edge-to-edge medium-rare with a hard sear. The marbling stays juicy and the fat softens.",
        listOf("1 ribeye, 1–1.5\" thick", "Kosher salt and black pepper", "2 sprigs thyme", "2 cloves garlic, smashed", "1 tbsp butter"),
        listOf(PREHEAT, "Salt and pepper the steak generously. Add thyme and garlic to the bag. $SEAL", "Cook 1 to 4 hours.", SEAR, "Add butter for the last 30 seconds and spoon it over. Rest 2 minutes and slice."),
    ),
    Recipe(
        "Garlic Butter Filet", "Beef", 129.0, 90, "1–3 h",
        "Lean filet stays buttery-tender. Slightly lower temp because filet has little fat.",
        listOf("2 filets mignon, 1.5\" thick", "Salt and pepper", "3 tbsp butter", "3 cloves garlic, minced", "Fresh parsley"),
        listOf(PREHEAT, "Season filets and seal each in its own bag.", "Cook 1 to 3 hours.", "Melt butter with garlic in a small pan until fragrant.", SEAR, "Spoon the garlic butter over the top and finish with parsley."),
    ),
    Recipe(
        "Tri-Tip", "Beef", 132.0, 180, "3–6 h",
        "A cheap cut that slices like a steakhouse roast.",
        listOf("1 tri-tip, 2–3 lb", "2 tsp kosher salt", "1 tsp garlic powder", "1 tsp smoked paprika", "1 tsp black pepper"),
        listOf(PREHEAT, "Mix the spices and rub all over. $SEAL", "Cook 3 to 6 hours.", SEAR, "Slice thinly against the grain. Tri-tip's grain changes direction in the middle, so turn the roast as you go."),
    ),
    Recipe(
        "24-Hour Chuck Roast", "Beef", 135.0, 1440, "24–36 h",
        "Pot-roast tenderness at a rosy medium-rare. Chuck that eats like prime rib.",
        listOf("1 chuck roast, 2–3 lb", "Salt and pepper", "1 tbsp Worcestershire", "4 sprigs rosemary", "4 cloves garlic"),
        listOf(PREHEAT, "Season well. Add Worcestershire, rosemary and garlic to the bag. $SEAL", "Cook 24 to 36 hours. Cover the pot with foil or plastic wrap to slow evaporation and top up water if needed.", SEAR, "Slice and serve. Strain the bag juices into a pan and reduce for a quick jus."),
    ),
    Recipe(
        "Braised-Style Short Ribs", "Beef", 140.0, 2160, "36–48 h",
        "Fall-apart texture that still holds a slice, without drying out.",
        listOf("3 lb bone-in short ribs", "Salt and pepper", "2 tbsp soy sauce", "2 tbsp brown sugar", "1 tbsp tomato paste", "2 cloves garlic"),
        listOf(PREHEAT, "Season ribs. Whisk soy sauce, sugar, tomato paste and garlic, and add to the bag. $SEAL", "Cook 36 to 48 hours. Cover the pot to limit evaporation.", "Pour the bag liquid into a pan and simmer until glossy.", "Sear or broil the ribs until browned, then glaze with the sauce."),
    ),
    Recipe(
        "Juicy Burgers", "Beef", 137.0, 60, "45 min–2 h",
        "Thick, medium burgers with no gray band. Sear right before serving.",
        listOf("1.5 lb ground beef, 80/20", "Salt and pepper", "4 slices cheese", "4 buns, toasted"),
        listOf(PREHEAT, "Form four thick patties, about 1\" each. Season. Seal flat in a single layer.", "Cook 45 minutes to 2 hours.", SEAR, "Add cheese right after flipping and cover the pan to melt."),
    ),

    // ---------------------------------------------------------------- poultry
    Recipe(
        "Weeknight Chicken Breast", "Poultry", 147.0, 90, "1.5–3 h",
        "Juicy, tender and fully safe. Holding at this temp pasteurizes the meat.",
        listOf("2 boneless chicken breasts", "Salt and pepper", "1 tsp garlic powder", "1 lemon, sliced", "1 tbsp olive oil"),
        listOf(PREHEAT, "Season the breasts and add lemon slices. $SEAL", "Cook 1.5 to 3 hours (thicker breasts need the longer end).", "Sear briefly for color, or chill and slice for salads and meal prep."),
    ),
    Recipe(
        "Crispy Chicken Thighs", "Poultry", 165.0, 120, "2–4 h",
        "Silky, rendered thighs with shatter-crisp skin.",
        listOf("6 bone-in, skin-on thighs", "Salt", "1 tsp smoked paprika", "1 tsp onion powder"),
        listOf(PREHEAT, "Season and seal in a single layer.", "Cook 2 to 4 hours.", "Pat the skin very dry. Place skin-side down in a cold cast iron pan, turn the heat to medium, and press flat until the skin is deep golden, 6–8 minutes."),
    ),
    Recipe(
        "Herb Turkey Breast", "Poultry", 146.0, 180, "3–5 h",
        "Turkey that's actually juicy. Great for the holidays or sandwiches.",
        listOf("1 boneless turkey breast, about 3 lb", "Salt and pepper", "2 tbsp butter", "Sage, thyme and rosemary"),
        listOf(PREHEAT, "Season and add butter and herbs to the bag. $SEAL", "Cook 3 to 5 hours.", "Roast at 450°F or broil skin-side up until browned, 8–10 minutes."),
    ),
    Recipe(
        "Duck Breast", "Poultry", 135.0, 120, "2–3 h",
        "Rosy medium duck with properly rendered skin.",
        listOf("2 duck breasts", "Salt and pepper", "1 tbsp honey", "Orange zest"),
        listOf(PREHEAT, "Score the skin in a crosshatch without cutting the meat. Season and seal.", "Cook 2 to 3 hours.", "Sear skin-side down in a dry pan over medium heat until crisp, 5–6 minutes. Flip for 30 seconds.", "Brush with honey and finish with orange zest."),
    ),

    // ---------------------------------------------------------------- pork
    Recipe(
        "Thick-Cut Pork Chops", "Pork", 140.0, 90, "1–4 h",
        "Slightly pink, juicy chops. No more dry pork.",
        listOf("2 bone-in pork chops, 1.5\" thick", "Salt and pepper", "2 sprigs thyme", "1 tbsp butter"),
        listOf(PREHEAT, "Season and seal with the thyme.", "Cook 1 to 4 hours.", SEAR, "Baste with butter for the last 30 seconds."),
    ),
    Recipe(
        "Pork Tenderloin", "Pork", 140.0, 120, "2–4 h",
        "Lean, quick and great for weeknights.",
        listOf("1 pork tenderloin", "Salt and pepper", "2 tbsp Dijon mustard", "1 tbsp maple syrup"),
        listOf(PREHEAT, "Trim the silver skin. Season and seal.", "Cook 2 to 4 hours.", "Mix mustard and maple syrup.", SEAR, "Brush with the glaze and slice into medallions."),
    ),
    Recipe(
        "Pulled Pork Shoulder", "Pork", 165.0, 1440, "18–24 h",
        "Shreddable pork with no smoker. Finish with sauce or a quick broil.",
        listOf("3–4 lb boneless pork shoulder", "2 tbsp brown sugar", "1 tbsp paprika", "1 tbsp salt", "1 tsp cumin", "1 tsp garlic powder"),
        listOf(PREHEAT, "Mix the rub and coat the pork. $SEAL", "Cook 18 to 24 hours. Cover the pot to limit evaporation.", "Shred with two forks and toss with some of the bag juices and your favorite BBQ sauce.", "For crispy bits, spread on a sheet pan and broil 3–4 minutes."),
    ),
    Recipe(
        "Pork Belly", "Pork", 170.0, 720, "10–14 h",
        "Melt-in-your-mouth layers with a crackling top.",
        listOf("2 lb skin-on pork belly", "Salt", "1 tsp five-spice", "2 tbsp soy sauce", "1 tbsp honey"),
        listOf(PREHEAT, "Rub the meat side with salt and five-spice. Seal flat.", "Cook 10 to 14 hours.", "Chill under a weight to press flat (optional but neater).", "Cut into slabs and crisp skin-side down in a hot pan, or under the broiler, until it crackles.", "Glaze with soy sauce and honey."),
    ),
    Recipe(
        "Baby Back Ribs", "Pork", 165.0, 720, "12–24 h",
        "Tender, juicy ribs that still have some bite.",
        listOf("1 rack baby back ribs", "Your favorite dry rub", "BBQ sauce"),
        listOf(PREHEAT, "Remove the membrane from the back. Rub generously. Cut the rack in half to fit and seal.", "Cook 12 hours for some bite, or up to 24 for fall-off-the-bone.", "Brush with sauce and broil or grill until sticky, 3–5 minutes."),
    ),

    // ---------------------------------------------------------------- seafood
    Recipe(
        "Silky Salmon", "Seafood", 125.0, 45, "40 min–1 h",
        "Buttery, just-set salmon. Go to 130°F for a firmer, flakier texture.",
        listOf("2 salmon fillets, skin on or off", "Salt", "1 tbsp olive oil", "Dill", "Lemon"),
        listOf(PREHEAT, "Salt the fillets 20 minutes ahead if you have time. Add oil and dill. $SEAL", "Cook 40 minutes to 1 hour.", "Lift out gently with a spatula; it's delicate. Crisp the skin in a hot pan if you left it on.", "Finish with lemon."),
    ),
    Recipe(
        "Butter-Poached Lobster Tails", "Seafood", 135.0, 45, "40 min–1 h",
        "Tender, sweet lobster that's very hard to overcook.",
        listOf("2–4 lobster tails, shelled", "4 tbsp butter", "Pinch of salt", "Chives"),
        listOf(PREHEAT, "Cut the shells with kitchen scissors and pull the meat out in one piece.", "Seal tails with butter and salt.", "Cook 40 minutes to 1 hour.", "Serve with the bag butter and chives."),
    ),
    Recipe(
        "Garlic Shrimp", "Seafood", 135.0, 30, "25–40 min",
        "Snappy, juicy shrimp every time.",
        listOf("1 lb large shrimp, peeled", "2 tbsp butter", "3 cloves garlic, sliced", "Red pepper flakes", "Salt"),
        listOf(PREHEAT, "Seal shrimp in a single layer with butter, garlic, chili flakes and salt.", "Cook 25 to 40 minutes.", "Serve right away over pasta or rice, or toss in a hot pan for 30 seconds."),
    ),
    Recipe(
        "Lemon Cod", "Seafood", 130.0, 30, "25–45 min",
        "Flaky white fish that stays moist.",
        listOf("2 cod fillets", "Salt and pepper", "2 tbsp butter", "Lemon slices", "Parsley"),
        listOf(PREHEAT, "Season and seal with butter and lemon.", "Cook 25 to 45 minutes.", "Plate gently and spoon the bag butter over. Finish with parsley."),
    ),

    // ---------------------------------------------------------------- eggs
    Recipe(
        "Jammy Soft Eggs", "Eggs", 145.0, 45, "45 min–1 h",
        "Custardy whites and a thick, jammy yolk. Perfect for toast or ramen.",
        listOf("Eggs, straight from the fridge", "Flaky salt"),
        listOf(PREHEAT, "Lower the eggs gently into the water in their shells with a spoon. No bag needed.", "Cook 45 minutes to 1 hour.", "Crack into a bowl or onto toast. Finish with flaky salt."),
    ),
    Recipe(
        "Bacon & Cheese Egg Bites", "Eggs", 172.0, 60, "1 h",
        "Velvety café-style egg bites. Make a batch for the week.",
        listOf("6 eggs", "1/2 cup cottage cheese", "1/2 cup shredded Gruyère", "4 strips cooked bacon, chopped", "Salt and pepper", "4–6 small mason jars"),
        listOf(PREHEAT, "Blend eggs, cottage cheese, Gruyère, salt and pepper until smooth.", "Divide bacon among the greased jars and pour the egg mix over. Close the lids fingertip-tight.", "Lower the jars into the water and cook 1 hour.", "Eat right away or refrigerate up to 5 days."),
    ),
    Recipe(
        "Pasteurized Eggs", "Eggs", 135.0, 75, "75 min",
        "Safe raw-style eggs for Caesar dressing, mayo, eggnog or cookie dough.",
        listOf("Eggs, straight from the fridge"),
        listOf(PREHEAT, "Lower the eggs in gently.", "Cook exactly 75 minutes.", "Move to an ice bath, dry, and refrigerate. Mark them so they don't get mixed up."),
    ),

    // ---------------------------------------------------------------- vegetables
    Recipe(
        "Honey Glazed Carrots", "Vegetables", 183.0, 60, "1 h",
        "Tender, bright carrots that taste more like themselves.",
        listOf("1 lb carrots, peeled", "2 tbsp butter", "1 tbsp honey", "Salt", "Fresh thyme"),
        listOf(PREHEAT, "Seal carrots with butter, honey, salt and thyme in a single layer.", "Cook 1 hour.", "Pour everything into a hot pan and toss until glossy, 1–2 minutes."),
    ),
    Recipe(
        "Buttery Potatoes", "Vegetables", 190.0, 60, "1–1.5 h",
        "Creamy little potatoes, ready to smash and crisp.",
        listOf("1.5 lb baby potatoes", "3 tbsp butter", "Salt", "Rosemary", "2 cloves garlic"),
        listOf(PREHEAT, "Seal potatoes in a single layer with butter, salt, rosemary and garlic.", "Cook 1 to 1.5 hours.", "Smash each one flat and fry in a hot pan with oil until crisp."),
    ),
    Recipe(
        "Corn on the Cob", "Vegetables", 183.0, 30, "30 min",
        "Sweet, juicy corn with the butter sealed right in.",
        listOf("4 ears corn, husked", "4 tbsp butter", "Salt", "Optional: chili, lime, cotija"),
        listOf(PREHEAT, "Seal the corn with butter and salt.", "Cook 30 minutes.", "Roll in the bag butter and add toppings."),
    ),
    Recipe(
        "Crisp-Tender Asparagus", "Vegetables", 183.0, 12, "10–15 min",
        "Bright green asparagus that's tender but still snaps.",
        listOf("1 bunch asparagus, trimmed", "1 tbsp butter", "Salt", "Lemon zest"),
        listOf(PREHEAT, "Seal in a single layer with butter and salt.", "Cook 10 to 15 minutes.", "Finish with lemon zest."),
    ),

    // ---------------------------------------------------------------- desserts
    Recipe(
        "Crème Brûlée", "Desserts", 179.0, 60, "1 h",
        "Silky, perfectly set custard with no water bath in the oven.",
        listOf("2 cups heavy cream", "5 egg yolks", "1/3 cup sugar, plus more for the top", "1 tsp vanilla", "Pinch of salt", "4–6 small mason jars"),
        listOf(PREHEAT, "Whisk yolks, sugar, vanilla and salt. Stir in the cream without making foam.", "Pour into jars and close the lids fingertip-tight.", "Cook 1 hour, then chill at least 4 hours.", "Sprinkle sugar on top and torch (or broil) until caramelized."),
    ),
    Recipe(
        "Cheesecake Jars", "Desserts", 176.0, 90, "1.5 h",
        "Creamy, crack-free cheesecake in single servings.",
        listOf("16 oz cream cheese, softened", "1/2 cup sugar", "2 eggs", "1/2 cup sour cream", "1 tsp vanilla", "Graham cracker crumbs", "4–6 small mason jars"),
        listOf(PREHEAT, "Press a spoonful of graham crumbs into each jar.", "Beat cream cheese and sugar, then mix in eggs, sour cream and vanilla until smooth.", "Fill the jars and close the lids fingertip-tight.", "Cook 1.5 hours, then chill at least 4 hours. Top with fruit."),
    ),
)
