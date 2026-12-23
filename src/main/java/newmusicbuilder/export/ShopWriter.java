package newmusicbuilder.export;

import static newmusicbuilder.export.Text.quote;

import java.util.List;
import newmusicbuilder.export.ExportPlan.Item;

/** Writes the ShopX items: everything that has a price. */
final class ShopWriter {
    private ShopWriter() {}

    /** Every pack needs its own file name, because the game loads only one of two equal ones. */
    static String fileName(ExportPlan plan) {
        return "Shop_Music_" + plan.moduleId + ".lua";
    }

    static String write(ExportPlan plan, List<Item> items) {
        Text text = new Text()
                .line("if not (Shop and Shop.Items and Tab and Tab.SongsCassette and Tab.SongsVinyl and Tab.SongsCD) then")
                .line("\tprint(%s)", quote(plan.moduleId + ": the shop with its song tabs is not loaded, the songs are not sold"))
                .line("\treturn")
                .line("end")
                .line("");
        for (Item item : items) {
            String tab = switch (item.media()) {
                case CASSETTE -> "SongsCassette";
                case VINYL -> "SongsVinyl";
                case CD -> "SongsCD";
            };
            text.line("Shop.Items[%s] = {", quote(plan.moduleId + "." + item.id()))
                    .line("\ttab = Tab.%s, price = %d,", tab, item.price())
                    .line("}")
                    .line("");
        }
        return text.toString();
    }
}
