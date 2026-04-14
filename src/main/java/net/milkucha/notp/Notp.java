package net.milkucha.notp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.command.CommandManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.text.Text;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Notp implements ModInitializer {
	public static final String MODID = "notp";
	public static final Logger LOGGER = LoggerFactory.getLogger(MODID);

	private static List<Region> REGIONS = new ArrayList<>();
	private static String OUT_OF_BOUNDS_MESSAGE = "Player is outside the allowed teleport region! Travel must be done through space.";

	public static class Region {
		public int xMin, xMax, zMin, zMax;
		public String message;

		public Region() {}

		public Region(int xMin, int xMax, int zMin, int zMax, String message) {
			this.xMin = xMin;
			this.xMax = xMax;
			this.zMin = zMin;
			this.zMax = zMax;
			this.message = message;
		}

		public boolean contains(double x, double z) {
			return x >= xMin && x <= xMax && z >= zMin && z <= zMax;
		}

		@Override
		public String toString() {
			return "Region{xMin=" + xMin + ", xMax=" + xMax + ", zMin=" + zMin + ", zMax=" + zMax +
					", message=" + message + "}";
		}
	}

	@Override
	public void onInitialize() {
		loadConfig();
		LOGGER.info("Notp mod initialized with {} regions", REGIONS.size());
		for (int i = 0; i < REGIONS.size(); i++) {
			LOGGER.info("  region[{}] = {}", i, REGIONS.get(i));
		}
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			dispatcher.register(
				CommandManager.literal("notp")
					.requires(source -> source.hasPermissionLevel(2))
					.then(CommandManager.literal("reload")
						.executes(context -> {
							loadConfig();
							context.getSource().sendFeedback(
								() -> Text.literal("notp: config reloaded (" + REGIONS.size() + " regions)"),
								true
							);
							return 1;
						})
					)
			)
		);
	}

	private static void loadConfig() {
		try {
			Path configDir = FabricLoader.getInstance().getConfigDir();
			Path configFilePath = configDir.resolve(MODID + ".json");

			Files.createDirectories(configDir);

			Gson gson = new GsonBuilder().setPrettyPrinting().create();
			Config cfg;

			if (Files.exists(configFilePath)) {
				try (Reader reader = Files.newBufferedReader(configFilePath)) {
					Type type = new TypeToken<Config>(){}.getType();
					cfg = gson.fromJson(reader, type);
				} catch (Exception e) {
					LOGGER.error("Failed to parse config file {}, falling back to defaults",
							configFilePath.toAbsolutePath(), e);
					cfg = defaultConfig();
				}
			} else {
				cfg = defaultConfig();
				try (Writer writer = Files.newBufferedWriter(configFilePath)) {
					gson.toJson(cfg, writer);
					LOGGER.info("Wrote default config to {}", configFilePath.toAbsolutePath());
				} catch (Exception e) {
					LOGGER.error("Failed to write default config to {}", configFilePath.toAbsolutePath(), e);
				}
			}

			if (cfg.outOfBoundsMessage != null && !cfg.outOfBoundsMessage.isBlank()) {
				OUT_OF_BOUNDS_MESSAGE = cfg.outOfBoundsMessage;
			}

			if (cfg.regions == null || cfg.regions.isEmpty()) {
				REGIONS = defaultRegions();
			} else {
				List<Region> cleaned = new ArrayList<>();
				for (Region r : cfg.regions) {
					if (r != null) cleaned.add(r);
					else LOGGER.warn("Found null region entry in config, skipping");
				}
				REGIONS = cleaned.isEmpty() ? defaultRegions() : cleaned;
			}

		} catch (Exception e) {
			LOGGER.error("Failed to load config", e);
			REGIONS = defaultRegions();
		}
	}

	private static List<Region> defaultRegions() {
		List<Region> defaults = new ArrayList<>();
		defaults.add(new Region(-250, 250, -250, 250,
				"Player is outside the allowed teleport region! Travel must be done through space."));
		return defaults;
	}

	private static Config defaultConfig() {
		Config cfg = new Config();
		cfg.regions.add(new Region(-250, 250, -250, 250,
				"Player is outside the allowed teleport region! Travel must be done through space."));
		return cfg;
	}

	public static Region getRegion(double x, double z) {
		if (REGIONS == null || REGIONS.isEmpty()) return null;
		for (Region r : REGIONS) {
			if (r != null && r.contains(x, z)) return r;
		}
		return null;
	}

	public static boolean canTeleport(double srcX, double srcZ, double dstX, double dstZ) {
		Region srcRegion = getRegion(srcX, srcZ);
		return srcRegion != null && srcRegion.contains(dstX, dstZ);
	}

	public static SimpleCommandExceptionType getExceptionForRegion(Region region) {
		String msg = (region != null && region.message != null && !region.message.isBlank())
				? region.message
				: OUT_OF_BOUNDS_MESSAGE;
		return new SimpleCommandExceptionType(Text.literal(msg));
	}

	public static String debugRegionInfo(double srcX, double srcZ, double dstX, double dstZ) {
		Region src = getRegion(srcX, srcZ);
		Region dst = getRegion(dstX, dstZ);
		return "src=(" + srcX + "," + srcZ + ") -> " + (src == null ? "NONE" : src.toString())
				+ " ; dst=(" + dstX + "," + dstZ + ") -> " + (dst == null ? "NONE" : dst.toString());
	}

	private static class Config {
		List<Region> regions = new ArrayList<>();
		String outOfBoundsMessage;
	}
}
