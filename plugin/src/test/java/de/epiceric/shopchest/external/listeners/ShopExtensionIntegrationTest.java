package de.epiceric.shopchest.external.listeners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import de.epiceric.shopchest.ShopChest;
import de.epiceric.shopchest.config.Config;
import de.epiceric.shopchest.event.ShopExtendEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShopExtensionIntegrationTest {
    private final boolean townyEnabled = Config.enableTownyIntegration;
    private final boolean skyBlockEnabled = Config.enableUSkyblockIntegration;
    private final boolean griefPreventionEnabled = Config.enableGriefPreventionIntegration;
    private final boolean plotSquaredEnabled = Config.enablePlotsquaredIntegration;
    private final boolean aSkyBlockEnabled = Config.enableASkyblockIntegration;

    @AfterEach
    void restoreIntegrationSettings() {
        Config.enableTownyIntegration = townyEnabled;
        Config.enableUSkyblockIntegration = skyBlockEnabled;
        Config.enableGriefPreventionIntegration = griefPreventionEnabled;
        Config.enablePlotsquaredIntegration = plotSquaredEnabled;
        Config.enableASkyblockIntegration = aSkyBlockEnabled;
    }

    @Test
    void skipsTownyWhenOnlyPlotSquaredIsEnabled() {
        Config.enableTownyIntegration = false;
        Config.enablePlotsquaredIntegration = true;
        ShopExtendEvent event = mock(ShopExtendEvent.class);

        new TownyListener(mock(ShopChest.class)).onExtendShop(event);

        verifyNoInteractions(event);
    }

    @Test
    void skipsUSkyBlockWhenOnlyPlotSquaredIsEnabled() {
        Config.enableUSkyblockIntegration = false;
        Config.enablePlotsquaredIntegration = true;
        ShopExtendEvent event = mock(ShopExtendEvent.class);

        new USkyBlockListener(mock(ShopChest.class)).onExtendShop(event);

        verifyNoInteractions(event);
    }

    @Test
    void skipsGriefPreventionWhenOnlyASkyBlockIsEnabled() {
        Config.enableGriefPreventionIntegration = false;
        Config.enableASkyblockIntegration = true;
        ShopExtendEvent event = mock(ShopExtendEvent.class);

        new GriefPreventionListener(mock(ShopChest.class)).onExtendShop(event);

        verifyNoInteractions(event);
    }

    @ParameterizedTest
    @CsvSource({"Default,RESIDENTIAL", "Shop,COMMERCIAL", "Arena,ARENA", "Embassy,EMBASSY",
            "Wilds,WILDS", "Spleef,SPLEEF", "Inn,INN", "Jail,JAIL", "Farm,FARM", "Bank,BANK"})
    void preservesExistingTownyConfigurationKeys(String townyName, String expectedKey) {
        assertEquals(expectedKey, TownyListener.configuredPlotType(townyName));
    }
}
