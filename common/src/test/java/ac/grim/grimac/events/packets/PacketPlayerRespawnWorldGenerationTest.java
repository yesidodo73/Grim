package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.events.packets.worldreader.BasePacketWorldReader;
import ac.grim.grimac.manager.CheckManager;
import ac.grim.grimac.manager.SetbackTeleportUtil;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.predictionengine.PointThreeEstimator;
import ac.grim.grimac.predictionengine.blockeffects.CompensatedGeysers;
import ac.grim.grimac.utils.anticheat.PlayerDataManager;
import ac.grim.grimac.utils.chunks.ChunkSectionCache;
import ac.grim.grimac.utils.chunks.Column;
import ac.grim.grimac.utils.data.PacketStateData;
import ac.grim.grimac.utils.data.VehicleData;
import ac.grim.grimac.utils.latency.CompensatedCameraEntity;
import ac.grim.grimac.utils.latency.CompensatedEntities;
import ac.grim.grimac.utils.latency.CompensatedWorld;
import ac.grim.grimac.utils.latency.LatencyUtils;
import ac.grim.grimac.utils.math.Vector3dm;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.world.Difficulty;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.chunk.impl.v_1_18.Chunk_v1_18;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionType;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypeRef;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.settings.PacketEventsSettings;
import com.github.retrooper.packetevents.util.LogManager;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChangeGameState;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerJoinGame;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRespawn;
import io.github.retrooper.packetevents.impl.netty.NettyManagerImpl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

class PacketPlayerRespawnWorldGenerationTest {
    private static final ClientVersion CLIENT = ClientVersion.V_26_3;
    private static PacketEventsAPI<?> previousApi;

    private User user;
    private GrimPlayer player;
    private Map<User, GrimPlayer> players;
    private PacketPlayerRespawn respawnListener;
    private BasePacketWorldReader worldReader;
    private DimensionType netherDim;
    private DimensionType overworldDim;

    @BeforeAll
    static void initPacketEvents() {
        previousApi = PacketEvents.getAPI();
        PacketEventsAPI<?> api = mock(PacketEventsAPI.class);
        ServerManager server = mock(ServerManager.class);
        when(api.getNettyManager()).thenReturn(new NettyManagerImpl());
        when(api.getServerManager()).thenReturn(server);
        when(api.getSettings()).thenReturn(new PacketEventsSettings());
        when(api.getLogManager()).thenReturn(mock(LogManager.class));
        when(server.getVersion()).thenReturn(ServerVersion.V_26_3);
        PacketEvents.setAPI(api);
    }

    @AfterAll
    static void restorePacketEvents() {
        PacketEvents.setAPI(previousApi);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws ReflectiveOperationException {
        user = mock(User.class);
        player = mock(GrimPlayer.class);

        when(user.getClientVersion()).thenReturn(CLIENT);
        when(user.getName()).thenReturn("TestPlayer");
        when(player.getClientVersion()).thenReturn(CLIENT);

        AtomicInteger lastSent = new AtomicInteger(0);
        AtomicInteger lastReceived = new AtomicInteger(0);
        set(GrimPlayer.class, player, "user", user);
        set(GrimPlayer.class, player, "uuid", UUID.randomUUID());
        set(GrimPlayer.class, player, "lastTransactionSent", lastSent);
        set(GrimPlayer.class, player, "lastTransactionReceived", lastReceived);
        set(GrimPlayer.class, player, "latencyUtils", new LatencyUtils(player));
        set(GrimPlayer.class, player, "packetStateData", new PacketStateData());
        set(GrimPlayer.class, player, "filterMojangStupidityOnMojangStupidity", new Vector3dm());
        set(GrimPlayer.class, player, "vehicleData", new VehicleData());
        set(GrimPlayer.class, player, "pointThreeEstimator", mock(PointThreeEstimator.class));
        set(GrimPlayer.class, player, "compensatedGeysers", new CompensatedGeysers());
        set(GrimPlayer.class, player, "compensatedEntities", new CompensatedEntities(player));
        set(GrimPlayer.class, player, "compensatedWorld", new CompensatedWorld(player));
        set(GrimPlayer.class, player, "cameraEntity", new CompensatedCameraEntity(player));
        CheckManager checkManager = mock(CheckManager.class);
        when(checkManager.get(any())).thenAnswer(inv -> mock((Class<?>) inv.getArgument(0)));
        set(GrimPlayer.class, player, "checkManager", checkManager);
        set(GrimPlayer.class, player, "possibleEyeHeights", new double[][]{{1.62, 1.27, 0.4}, {1.27, 1.62, 0.4}, {0.4, 1.62, 1.27}});

        SetbackTeleportUtil setbackUtil = mock(SetbackTeleportUtil.class);
        set(SetbackTeleportUtil.class, setbackUtil, "pendingTeleports", new ConcurrentLinkedQueue<>());
        when(player.getSetbackTeleportUtil()).thenReturn(setbackUtil);

        doAnswer(inv -> {
            player.lastTransactionSent.incrementAndGet();
            return null;
        }).when(player).sendTransaction();
        doCallRealMethod().when(player).getLastTransactionSent();
        doCallRealMethod().when(player).getLastTransactionReceived();
        doCallRealMethod().when(player).addRealTimeTask(anyInt(), any());
        doCallRealMethod().when(player).addRealTimeTaskNow(any());
        doCallRealMethod().when(player).addRealTimeTaskNext(any());

        Field map = PlayerDataManager.class.getDeclaredField("playerDataMap");
        map.setAccessible(true);
        players = (Map<User, GrimPlayer>) map.get(GrimAPI.INSTANCE.getPlayerDataManager());
        players.put(user, player);

        respawnListener = new PacketPlayerRespawn();
        worldReader = new BasePacketWorldReader();

        netherDim = mockDimension("minecraft:the_nether", -1, 0, 256);
        overworldDim = mockDimension("minecraft:overworld", 0, -64, 384);
    }

    @AfterEach
    void tearDown() {
        if (players != null && user != null) {
            players.remove(user);
        }
        if (player != null && player.compensatedWorld != null) {
            ChunkSectionCache.releaseSharedSections(player.compensatedWorld);
        }
    }

    private static void set(Class<?> type, Object owner, String name, Object value) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    private static DimensionType mockDimension(String name, int id, int minY, int height) {
        DimensionType dim = mock(DimensionType.class);
        when(dim.getName()).thenReturn(com.github.retrooper.packetevents.resources.ResourceLocation.minecraft(name.replace("minecraft:", "")));
        when(dim.getId(any())).thenReturn(id);
        when(dim.getMinY()).thenReturn(minY);
        when(dim.getHeight()).thenReturn(height);
        return dim;
    }

    private static BaseChunk[] createSections(int sectionCount, int minHeight, int localX, int worldY, int localZ, StateType block) {
        BaseChunk[] sections = new BaseChunk[sectionCount];
        int offsetY = worldY - minHeight;
        int sectionIndex = offsetY >> 4;
        Chunk_v1_18 section = new Chunk_v1_18();
        section.set(0, 0, 0, 0);
        int stateId = WrappedBlockState.getDefaultState(CompensatedWorld.blockVersion, block).getGlobalId();
        section.set(localX & 0xF, offsetY & 0xF, localZ & 0xF, stateId);
        sections[sectionIndex] = section;
        return sections;
    }

    private void sendJoinGame(DimensionType dim, String worldName) {
        PacketSendEvent event = mock(PacketSendEvent.class);
        when(event.getUser()).thenReturn(user);
        when(event.getServerVersion()).thenReturn(ServerVersion.V_26_3);
        when(event.getPacketType()).thenReturn(PacketType.Play.Server.JOIN_GAME);
        WrapperPlayServerJoinGame join = new WrapperPlayServerJoinGame(
                1, false, GameMode.SURVIVAL, GameMode.SURVIVAL, List.of(worldName),
                null, new DimensionTypeRef.DirectRef(dim, CLIENT), Difficulty.NORMAL, worldName, 0L, 20, 10, 10,
                false, true, false, false, null, null
        );
        doReturn(join).when(event).getLastUsedWrapper();

        respawnListener.onPacketSend(event);
    }

    private List<Runnable> sendRespawn(DimensionType dim, String worldName) {
        List<Runnable> tasksAfterSend = new ArrayList<>();
        PacketSendEvent event = mock(PacketSendEvent.class);
        when(event.getUser()).thenReturn(user);
        when(event.getServerVersion()).thenReturn(ServerVersion.V_26_3);
        when(event.getPacketType()).thenReturn(PacketType.Play.Server.RESPAWN);
        when(event.getTasksAfterSend()).thenReturn(tasksAfterSend);

        WrapperPlayServerRespawn respawn = new WrapperPlayServerRespawn(
                new DimensionTypeRef.DirectRef(dim, CLIENT), worldName, Difficulty.NORMAL, 0L, GameMode.SURVIVAL, GameMode.SURVIVAL,
                false, false, (byte) 0, null, null, 0
        );
        doReturn(respawn).when(event).getLastUsedWrapper();

        respawnListener.onPacketSend(event);
        return tasksAfterSend;
    }

    private void sendChunk(int chunkX, int chunkZ, BaseChunk[] sections) {
        PacketSendEvent event = mock(PacketSendEvent.class);
        when(event.getUser()).thenReturn(user);
        when(event.getTasksAfterSend()).thenReturn(new ArrayList<>());
        worldReader.addChunkToCache(event, player, sections, true, chunkX, chunkZ, null);
    }

    private void sendBlockChange(int x, int y, int z, StateType block) {
        PacketSendEvent event = mock(PacketSendEvent.class);
        when(event.getUser()).thenReturn(user);
        when(event.getServerVersion()).thenReturn(ServerVersion.V_26_3);
        when(event.getPacketType()).thenReturn(PacketType.Play.Server.BLOCK_CHANGE);
        WrapperPlayServerBlockChange packet = new WrapperPlayServerBlockChange(
                new Vector3i(x, y, z),
                WrappedBlockState.getDefaultState(CompensatedWorld.blockVersion, block).getGlobalId()
        );
        doReturn(packet).when(event).getLastUsedWrapper();

        worldReader.handleBlockChange(player, event);
    }

    private void sendRainState(WrapperPlayServerChangeGameState.Reason reason) {
        PacketSendEvent event = mock(PacketSendEvent.class);
        when(event.getUser()).thenReturn(user);
        when(event.getServerVersion()).thenReturn(ServerVersion.V_26_3);
        when(event.getPacketType()).thenReturn(PacketType.Play.Server.CHANGE_GAME_STATE);
        WrapperPlayServerChangeGameState packet = new WrapperPlayServerChangeGameState(reason, 0f);
        doReturn(packet).when(event).getLastUsedWrapper();

        worldReader.onPacketSend(event);
    }

    private void receivePong(int transaction) {
        player.lastTransactionReceived.set(transaction);
        player.latencyUtils.handleNettySyncTransaction(transaction);
    }

    @Test
    void overworldChunkArrivingAtT1BeforeRespawnPromiseCompletesIsNotWipedAtT2() {
        // 1. Player starts in the Nether with chunk (0, 0) loaded
        sendJoinGame(netherDim, "world_nether");
        sendChunk(0, 0, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK));
        sendChunk(5, 5, createSections(16, 0, 2, 64, 2, StateTypes.NETHERRACK));
        assertEquals(StateTypes.NETHERRACK, player.compensatedWorld.getBlock(1, 64, 1).getType());

        // 2. RESPAWN to Overworld: PING #1 -> T1 = 1, PING #2 deferred in tasksAfterSend
        List<Runnable> afterRespawn = sendRespawn(overworldDim, "world");
        assertEquals(1, player.lastTransactionSent.get());
        assertEquals(1, player.compensatedWorld.getWorldGeneration());

        // 3. Overworld CHUNK_DATA, BLOCK_CHANGE, and rain arrive BEFORE RESPAWN's Netty promise finishes (lastTransactionSent is STILL T1 = 1!)
        BaseChunk[] overworldSections = createSections(24, -64, 1, 64, 1, StateTypes.STONE);
        // Also place deepslate below y=0 to verify minHeight=-64 indexing
        int deepslateId = WrappedBlockState.getDefaultState(CompensatedWorld.blockVersion, StateTypes.DEEPSLATE).getGlobalId();
        Chunk_v1_18 negSection = new Chunk_v1_18();
        negSection.set(0, 0, 0, 0);
        negSection.set(1, (-32 - (-64)) & 0xF, 1, deepslateId);
        overworldSections[(-32 - (-64)) >> 4] = negSection;

        sendChunk(0, 0, overworldSections);
        sendBlockChange(2, 64, 2, StateTypes.DIAMOND_BLOCK);
        sendRainState(WrapperPlayServerChangeGameState.Reason.BEGIN_RAINING);

        // 4. PONG #1 (T1 = 1) arrives before RESPAWN's T2 runs: Nether state must remain intact
        receivePong(1);
        assertEquals(0, player.compensatedWorld.getMinHeight());
        assertEquals(StateTypes.NETHERRACK, player.compensatedWorld.getBlock(1, 64, 1).getType());

        // 5. RESPAWN's Netty promise completes -> PING #2 (T2 = 2) sent, then PONG #2 arrives
        afterRespawn.forEach(Runnable::run);
        assertEquals(2, player.lastTransactionSent.get());
        receivePong(2);

        // Overworld chunk and updates must survive T2 cleanup with correct Overworld minHeight (-64)
        assertEquals(-64, player.compensatedWorld.getMinHeight());
        assertEquals(1, player.compensatedWorld.getAppliedWorldGeneration());
        assertTrue(player.compensatedWorld.isChunkLoaded(0, 0));
        assertFalse(player.compensatedWorld.isChunkLoaded(5, 5), "Old Nether chunk must be removed at T2");
        assertEquals(StateTypes.STONE, player.compensatedWorld.getBlock(1, 64, 1).getType());
        assertEquals(StateTypes.DEEPSLATE, player.compensatedWorld.getBlock(1, -32, 1).getType());
        assertEquals(StateTypes.DIAMOND_BLOCK, player.compensatedWorld.getBlock(2, 64, 2).getType());
        assertEquals(StateTypes.AIR, player.compensatedWorld.getBlock(2, 0, 2).getType(), "Block change must not corrupt wrong section");
        assertTrue(player.compensatedWorld.isRaining, "Overworld rain packet arriving after RESPAWN must not be wiped at T2");
    }

    @Test
    void applyWorldChangeRemovesOnlyOldGenerationColumnsAndPreservesNewGenerationColumns() {
        sendJoinGame(netherDim, "world_nether");
        Column oldChunkA = new Column(1, 1, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK), new long[16], 0, 0);
        Column oldChunkB = new Column(2, 2, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK), new long[16], 0, 0);
        Column newChunk = new Column(0, 0, createSections(24, -64, 1, 64, 1, StateTypes.STONE), new long[24], 1, 1);

        player.compensatedWorld.chunks.put(CompensatedWorld.chunkPositionToLong(1, 1), oldChunkA);
        player.compensatedWorld.chunks.put(CompensatedWorld.chunkPositionToLong(2, 2), oldChunkB);
        player.compensatedWorld.chunks.put(CompensatedWorld.chunkPositionToLong(0, 0), newChunk);

        player.compensatedWorld.applyWorldChange(1);
        player.compensatedWorld.setDimension(overworldDim, user);

        assertEquals(1, player.compensatedWorld.getAppliedWorldGeneration());
        assertFalse(player.compensatedWorld.isChunkLoaded(1, 1));
        assertFalse(player.compensatedWorld.isChunkLoaded(2, 2));
        assertTrue(player.compensatedWorld.isChunkLoaded(0, 0));
        assertEquals(StateTypes.STONE, player.compensatedWorld.getBlock(1, 64, 1).getType());
    }

    @Test
    void staleOldWorldTasksArrivingAfterT2CannotOverwriteOrDeleteNewWorldChunks() {
        sendJoinGame(netherDim, "world_nether");
        List<Runnable> afterRespawn = sendRespawn(overworldDim, "world");
        sendChunk(0, 0, createSections(24, -64, 1, 64, 1, StateTypes.STONE));
        afterRespawn.forEach(Runnable::run);
        receivePong(1);
        receivePong(2);

        assertEquals(1, player.compensatedWorld.getAppliedWorldGeneration());
        assertEquals(StateTypes.STONE, player.compensatedWorld.getBlock(1, 64, 1).getType());

        // Stale gen 0 addToCache targeting (0, 0) and empty (3, 3) must be dropped
        Column staleOverwrite = new Column(0, 0, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK), new long[16], 1, 0);
        Column staleInsert = new Column(3, 3, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK), new long[16], 1, 0);
        player.compensatedWorld.addToCache(staleOverwrite, 0, 0, null);
        player.compensatedWorld.addToCache(staleInsert, 3, 3, null);

        // Stale gen 0 removeChunkLater targeting (0, 0) must be dropped
        player.compensatedWorld.removeChunkLater(0, 0, 0);

        // Stale gen 0 updateBlock targeting (1, 64, 1) must be dropped
        int airId = WrappedBlockState.getDefaultState(CompensatedWorld.blockVersion, StateTypes.AIR).getGlobalId();
        player.compensatedWorld.updateBlock(1, 64, 1, airId, 0);

        // Stale gen 0 partial section merge targeting (0, 0) must be dropped
        ChunkSectionCache.mergeIncomingSections(player.compensatedWorld, 0, 0, createSections(24, -64, 1, 64, 1, StateTypes.NETHERRACK), 0);

        assertTrue(player.compensatedWorld.isChunkLoaded(0, 0));
        assertFalse(player.compensatedWorld.isChunkLoaded(3, 3));
        assertEquals(StateTypes.STONE, player.compensatedWorld.getBlock(1, 64, 1).getType());

        // Current-generation (gen 1) update and unload must still apply normally
        int goldId = WrappedBlockState.getDefaultState(CompensatedWorld.blockVersion, StateTypes.GOLD_BLOCK).getGlobalId();
        player.compensatedWorld.updateBlock(1, 64, 1, goldId, 1);
        assertEquals(StateTypes.GOLD_BLOCK, player.compensatedWorld.getBlock(1, 64, 1).getType());

        player.compensatedWorld.removeChunkLater(0, 0, 1);
        assertFalse(player.compensatedWorld.isChunkLoaded(0, 0));
    }

    @Test
    void multipleRapidWorldChangesBeforePromisesFinishResolveCleanly() {
        // Start in Overworld (gen 0)
        sendJoinGame(overworldDim, "world");
        sendChunk(0, 0, createSections(24, -64, 1, 64, 1, StateTypes.GRASS_BLOCK));
        sendChunk(9, 9, createSections(24, -64, 1, 64, 1, StateTypes.GRASS_BLOCK));
        assertEquals(StateTypes.GRASS_BLOCK, player.compensatedWorld.getBlock(1, 64, 1).getType());

        // RESPAWN #1: Overworld -> Nether (T1 = 1, T2 = 2, gen = 1); do NOT run tasksAfterSend yet
        List<Runnable> afterRespawn1 = sendRespawn(netherDim, "world_nether");
        assertEquals(1, player.lastTransactionSent.get());
        assertEquals(1, player.compensatedWorld.getWorldGeneration());

        // Nether chunks arrive while lastTransactionSent is still 1
        sendChunk(0, 0, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK));
        sendChunk(2, 2, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK));

        // RESPAWN #2: Nether -> Overworld immediately BEFORE RESPAWN #1's T2 has executed!
        // Because send-side world tracking updated to "world_nether" on RESPAWN #1, this MUST be detected as a world change.
        List<Runnable> afterRespawn2 = sendRespawn(overworldDim, "world");
        assertEquals(2, player.lastTransactionSent.get());
        assertEquals(2, player.compensatedWorld.getWorldGeneration());

        // Destination Overworld chunk arrives while lastTransactionSent is still 2
        sendChunk(0, 0, createSections(24, -64, 1, 64, 1, StateTypes.DIAMOND_BLOCK));

        // Promises complete and PONGs arrive in order
        afterRespawn1.forEach(Runnable::run);
        afterRespawn2.forEach(Runnable::run);

        receivePong(1);
        assertEquals(0, player.compensatedWorld.getAppliedWorldGeneration());
        assertEquals(StateTypes.GRASS_BLOCK, player.compensatedWorld.getBlock(1, 64, 1).getType());

        receivePong(2);
        assertEquals(1, player.compensatedWorld.getAppliedWorldGeneration());
        assertEquals("world_nether", player.worldName);
        assertFalse(player.compensatedWorld.isChunkLoaded(9, 9));
        assertTrue(player.compensatedWorld.isChunkLoaded(2, 2));
        assertEquals(StateTypes.NETHERRACK, player.compensatedWorld.getBlock(1, 64, 1).getType());

        receivePong(3);
        assertEquals(2, player.compensatedWorld.getAppliedWorldGeneration());
        assertEquals("world", player.worldName);
        assertEquals(-64, player.compensatedWorld.getMinHeight());
        assertFalse(player.compensatedWorld.isChunkLoaded(2, 2), "Intermediate Nether chunk must be cleared on second world change");
        assertTrue(player.compensatedWorld.isChunkLoaded(0, 0));
        assertEquals(StateTypes.DIAMOND_BLOCK, player.compensatedWorld.getBlock(1, 64, 1).getType());
    }

    @Test
    void sameWorldRespawnDoesNotAdvanceWorldGenerationOrClearChunks() {
        sendJoinGame(overworldDim, "world");
        sendChunk(0, 0, createSections(24, -64, 1, 64, 1, StateTypes.STONE));

        List<Runnable> afterRespawn = sendRespawn(overworldDim, "world");
        assertEquals(0, player.compensatedWorld.getWorldGeneration());

        afterRespawn.forEach(Runnable::run);
        receivePong(1);
        receivePong(2);

        assertEquals(0, player.compensatedWorld.getAppliedWorldGeneration());
        assertTrue(player.compensatedWorld.isChunkLoaded(0, 0));
        assertEquals(StateTypes.STONE, player.compensatedWorld.getBlock(1, 64, 1).getType());
    }

    @Test
    void staleOldGenerationChunkAndUnloadCannotClobberNewGenerationChunkBeforeT2() {
        sendJoinGame(netherDim, "world_nether");
        // Simulate a gen-1 chunk already in the cache before appliedWorldGeneration advances to 1
        Column newChunk = new Column(0, 0, createSections(24, -64, 1, 64, 1, StateTypes.STONE), new long[24], 1, 1);
        player.compensatedWorld.chunks.put(CompensatedWorld.chunkPositionToLong(0, 0), newChunk);
        player.compensatedWorld.setDimension(overworldDim, user);

        // Stale gen-0 addToCache, removeChunkLater, and updateBlock arrive while appliedWorldGeneration is still 0
        Column staleOldChunk = new Column(0, 0, createSections(16, 0, 1, 64, 1, StateTypes.NETHERRACK), new long[16], 0, 0);
        player.compensatedWorld.addToCache(staleOldChunk, 0, 0, null);
        player.compensatedWorld.removeChunkLater(0, 0, 0);
        int airId = WrappedBlockState.getDefaultState(CompensatedWorld.blockVersion, StateTypes.AIR).getGlobalId();
        player.compensatedWorld.updateBlock(1, 64, 1, airId, 0);

        assertTrue(player.compensatedWorld.isChunkLoaded(0, 0));
        assertEquals(1, player.compensatedWorld.getChunk(0, 0).worldGeneration());
        assertEquals(StateTypes.STONE, player.compensatedWorld.getBlock(1, 64, 1).getType());
    }
}
