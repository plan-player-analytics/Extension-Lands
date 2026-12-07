/*
    Copyright(c) 2021 AuroraLS3

    The MIT License(MIT)

    Permission is hereby granted, free of charge, to any person obtaining a copy
    of this software and associated documentation files(the "Software"), to deal
    in the Software without restriction, including without limitation the rights
    to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
    copies of the Software, and to permit persons to whom the Software is
    furnished to do so, subject to the following conditions :
    The above copyright notice and this permission notice shall be included in
    all copies or substantial portions of the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
    OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
    THE SOFTWARE.
*/
package net.playeranalytics.extension.lands;

import com.djrapitops.plan.extension.DataExtension;
import com.djrapitops.plan.extension.ElementOrder;
import com.djrapitops.plan.extension.Group;
import com.djrapitops.plan.extension.NotReadyException;
import com.djrapitops.plan.extension.annotation.*;
import com.djrapitops.plan.extension.builder.ExtensionDataBuilder;
import com.djrapitops.plan.extension.graph.DataPoint;
import com.djrapitops.plan.extension.graph.GraphFormatType;
import com.djrapitops.plan.extension.graph.GroupGraphDataSource;
import com.djrapitops.plan.extension.graph.SeriesMetadata;
import com.djrapitops.plan.extension.icon.Color;
import com.djrapitops.plan.extension.icon.Family;
import com.djrapitops.plan.extension.icon.Icon;
import com.djrapitops.plan.extension.table.Table;
import me.angeschossen.lands.api.LandsIntegration;
import me.angeschossen.lands.api.applicationframework.util.ULID;
import me.angeschossen.lands.api.framework.limit.Limit;
import me.angeschossen.lands.api.land.Land;
import me.angeschossen.lands.api.land.LandCategory;
import me.angeschossen.lands.api.memberholder.MemberHolder;
import me.angeschossen.lands.api.player.LandPlayer;
import me.angeschossen.lands.api.war.WarState;
import me.angeschossen.lands.api.war.WarStats;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * DataExtension.
 *
 * @author AuroraLS3
 */
@PluginInfo(name = "Lands", iconName = "umbrella-beach", iconFamily = Family.SOLID, color = Color.TEAL)
@TabInfo(tab = "Wars", iconName = "gavel", elementOrder = {ElementOrder.TABLE})
public class LandsExtension implements DataExtension {

    private final LandsIntegration lands;

    public LandsExtension() {
        Plugin plan = Bukkit.getPluginManager().getPlugin("Plan");
        if (plan == null) throw new NotReadyException(); // What are the odds
        lands = LandsIntegration.of(plan);
    }

    public LandsExtension(boolean forTesting) {
        lands = null;
    }

    LandsExtension(LandsIntegration lands) {
        this.lands = lands;
    }

    @Tab("Wars")
    @TableProvider
    public Table ongoingWars() {
        Table.Factory table = Table.builder()
                .columnOne("Attacker", Icon.called("gavel").build())
                .columnTwo("Defender", Icon.called("shield-alt").build())
                .columnThree("Status", Icon.called("signal").build())
                .columnFour("Time Left", Icon.called("clock").build());

        Set<ULID> addedWars = new HashSet<>();
        for (Land land : lands.getLands()) {
            addWarRow(table, addedWars, land.getWar());
            addWarRow(table, addedWars, land.getWarDeclaration());
        }
        return table.build();
    }

    private void addWarRow(Table.Factory table, Set<ULID> addedWars, WarState warState) {
        if (warState == null || !addedWars.add(warState.getULID())) return;

        MemberHolder attacker = warState.getAttacker();
        MemberHolder defender = warState.getDefender();
        table.addRow(attacker != null ? attacker.getName() : "Unknown",
                defender.getName(),
                warState.getState().name(),
                warState.getTimeLeftFormatted(null));
    }

    @GraphProvider(displayName = "Cumulative War Stats", sampleInterval = 10, sampleIntervalUnit = TimeUnit.MINUTES)
    public GroupGraphDataSource cumulativeWarStats() {
        return new GroupGraphDataSource() {
            @Override
            public Optional<DataPoint> getPoint(long currentTimestamp, String group) {
                if (group == null) throw new NotReadyException();
                Land land = lands.getLandByName(group);
                if (land == null) throw new NotReadyException();
                WarStats stats = land.getStats();
                long wins = stats.getWon();
                long losses = stats.getLost();
                long kills = stats.getKills();
                long deaths = stats.getDeaths();
                long captures = stats.getCaptures();

                return Optional.of(new DataPoint(currentTimestamp, wins, losses, kills, deaths, captures));
            }

            @Override
            public List<SeriesMetadata> getSeriesMetadata() {
                return List.of(
                        new SeriesMetadata("Wins", null, GraphFormatType.INTEGER, "#4caf50"),
                        new SeriesMetadata("Losses", null, GraphFormatType.INTEGER, "#f44336"),
                        new SeriesMetadata("Kills", null, GraphFormatType.INTEGER, "#2196f3"),
                        new SeriesMetadata("Deaths", null, GraphFormatType.INTEGER, "#9c27b0"),
                        new SeriesMetadata("Captures", null, GraphFormatType.INTEGER, "#ff9800")
                );
            }
        };
    }

    @GroupProvider(text = "Lands")
    public String[] landGroups(UUID playerUUID) {
        LandPlayer landPlayer = lands.getLandPlayer(playerUUID);
        if (landPlayer == null) throw new NotReadyException();

        return landPlayer.getLands().stream()
                .map(Land::getName)
                .toArray(String[]::new);
    }

    @DataBuilderProvider
    public ExtensionDataBuilder landGroupData(Group group) {
        if (group == null || group.getGroupName() == null) throw new NotReadyException();
        Land land = lands.getLandByName(group.getGroupName());
        if (land == null) throw new NotReadyException();

        Limit landSizeLimit = Limit.getById("land_size");
        Location spawn = land.getSpawn();
        LandCategory category = land.getCategory();

        ExtensionDataBuilder data = newExtensionDataBuilder()
                .addValue(String.class, valueBuilder("Land")
                        .priority(100)
                        .icon(Icon.called("umbrella-beach").of(Color.TEAL).build())
                        .buildString(land.getName()))
                .addValue(Long.class, valueBuilder("Claimed chunks")
                        .priority(90)
                        .icon(Icon.called("expand-arrows-alt").of(Color.TEAL).build())
                        .buildNumber((long) land.getChunksAmount()))
                .addValue(String.class, valueBuilder("Chunk limit")
                        .priority(80)
                        .icon(Icon.called("ruler").of(Color.TEAL).build())
                        .buildString(landSizeLimit != null
                                ? String.valueOf(land.getLimit(landSizeLimit))
                                : "Unlimited"))
                .addValue(Long.class, valueBuilder("Members")
                        .priority(70)
                        .icon(Icon.called("users").of(Color.TEAL).build())
                        .buildNumber((long) land.getMembersAmount()))
                .addValue(String.class, valueBuilder("Level")
                        .priority(60)
                        .icon(Icon.called("layer-group").of(Color.TEAL).build())
                        .buildString(land.getLevel().getName()))
                .addValue(String.class, valueBuilder("Category")
                        .priority(50)
                        .icon(Icon.called("tag").of(Color.TEAL).build())
                        .buildString(category != null ? category.getName() : "None"))
                .addValue(String.class, valueBuilder("Spawn")
                        .priority(40)
                        .icon(Icon.called("map-pin").of(Color.TEAL).build())
                        .buildString(spawn != null
                                ? spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ()
                                : "Unset"))
                .addValue(String.class, valueBuilder("Type")
                        .priority(30)
                        .icon(Icon.called("home").of(Color.TEAL).build())
                        .buildString(land.getLandType().name()));

        WarStats stats = land.getStats();
        data.addValue(Long.class, valueBuilder("War wins")
                        .priority(20)
                        .icon(Icon.called("trophy").of(Color.TEAL).build())
                        .buildNumber(stats.getWon()))
                .addValue(Long.class, valueBuilder("War losses")
                        .priority(19)
                        .icon(Icon.called("times").of(Color.TEAL).build())
                        .buildNumber(stats.getLost()))
                .addValue(Long.class, valueBuilder("War kills")
                        .priority(18)
                        .icon(Icon.called("crosshairs").of(Color.TEAL).build())
                        .buildNumber(stats.getKills()))
                .addValue(Long.class, valueBuilder("War deaths")
                        .priority(17)
                        .icon(Icon.called("skull").of(Color.TEAL).build())
                        .buildNumber(stats.getDeaths()))
                .addValue(Long.class, valueBuilder("War captures")
                        .priority(16)
                        .icon(Icon.called("flag").of(Color.TEAL).build())
                        .buildNumber(stats.getCaptures()));

        if (land.getNation() != null) {
            data.addValue(String.class, valueBuilder("Nation")
                    .priority(10)
                    .icon(Icon.called("flag").of(Color.TEAL).build())
                    .buildString(land.getNation().getName()));
        }
        return data;
    }

    @DataBuilderProvider
    public ExtensionDataBuilder playerData(UUID playerUUID) {
        LandPlayer landPlayer = lands.getLandPlayer(playerUUID);
        if (landPlayer == null) throw new NotReadyException();

        long totalLandSize = 0;
        long totalChunksAvailable = 0;
        Limit landSizeLimit = Limit.getById("land_size");

        Table.Factory table = Table.builder()
                .columnOne("Land", Icon.called("umbrella-beach").build())
                .columnTwo("Size", Icon.called("expand-arrows-alt").build())
                .columnThree("Spawn", Icon.called("map-pin").build())
                .columnFour("Members", Icon.called("users").build());

        Table.Factory detailsTable = Table.builder()
                .columnOne("Land", Icon.called("umbrella-beach").build())
                .columnTwo("Level", Icon.called("layer-group").build())
                .columnThree("Category", Icon.called("tag").build());

        Collection<? extends Land> playerLands = landPlayer.getLands();
        for (Land land : playerLands) {
            int size = land.getChunksAmount();
            totalLandSize += size;
            Location spawn = land.getSpawn();
            int maxChunks = landSizeLimit != null ? land.getLimit(landSizeLimit) : 0;
            totalChunksAvailable += maxChunks;
            String sizeDisplay = landSizeLimit != null ? size + " / " + maxChunks : size + " / limitless";
            table.addRow(land.getName(),
                    sizeDisplay,
                    spawn != null ? "x:" + spawn.getBlockX() + " z:" + spawn.getBlockZ() : "unset",
                    land.getMembersAmount());

            LandCategory category = land.getCategory();
            detailsTable.addRow(land.getName(),
                    land.getLevel().getName(),
                    category != null ? category.getName() :
                            "None");
        }

        return newExtensionDataBuilder()
                .addValue(Table.class, valueBuilder("lands")
                        .priority(100)
                        .buildTable(table.build(), Color.TEAL))
                .addValue(Table.class, valueBuilder("landDetails")
                        .priority(90)
                        .buildTable(detailsTable.build(), Color.TEAL))
                .addValue(String.class, valueBuilder("Claimed chunks")
                        .priority(80)
                        .icon(Icon.called("expand-arrows-alt").of(Color.TEAL).build())
                        .buildString(landSizeLimit != null ? totalLandSize + " / " + totalChunksAvailable : totalLandSize + " / limitless"));
    }
}