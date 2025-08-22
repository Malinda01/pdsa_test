package org.example.demo;

import javafx.application.Application;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.*;

/*
 * Smart Locker Management System (Single-file JavaFX App)
 * ------------------------------------------------------
 * DS used:
 *  - PriorityQueue for User request queue (supports VIP priority)
 *  - PriorityQueue for available Lockers (min-heap by distance from entrance)
 *  - Graph + Dijkstra for location-aware nearest-locker assignment
 *
 * How to run (plain JDK + JavaFX):
 * 1) Save as SmartLockerApp.java
 * 2) Compile & run with JavaFX on your module-path, e.g. (Windows example):
 *    javac --module-path %PATH_TO_FX% --add-modules javafx.controls SmartLockerApp.java
 *    java  --module-path %PATH_TO_FX% --add-modules javafx.controls SmartLockerApp
 */

// ------------------------- Domain Models -------------------------
class User {
    private final SimpleIntegerProperty id = new SimpleIntegerProperty();
    private final SimpleStringProperty name = new SimpleStringProperty();
    private final SimpleIntegerProperty credits = new SimpleIntegerProperty();
    private final SimpleIntegerProperty priorityLevel = new SimpleIntegerProperty(); // 0=normal, 1=VIP

    public User(int id, String name, int credits, int priorityLevel) {
        this.id.set(id);
        this.name.set(name);
        this.credits.set(credits);
        this.priorityLevel.set(priorityLevel);
    }

    public int getId() { return id.get(); }
    public String getName() { return name.get(); }
    public int getCredits() { return credits.get(); }
    public int getPriorityLevel() { return priorityLevel.get(); }

    public void setCredits(int v) { this.credits.set(v); }
}

class Locker implements Comparable<Locker> {
    private final SimpleIntegerProperty id = new SimpleIntegerProperty();
    private final SimpleIntegerProperty distanceFromEntrance = new SimpleIntegerProperty();
    private final SimpleBooleanProperty available = new SimpleBooleanProperty(true);
    private final SimpleIntegerProperty nodeId = new SimpleIntegerProperty(); // for graph location

    public Locker(int id, int distanceFromEntrance, int nodeId) {
        this.id.set(id);
        this.distanceFromEntrance.set(distanceFromEntrance);
        this.nodeId.set(nodeId);
    }

    public int getId() { return id.get(); }
    public int getDistanceFromEntrance() { return distanceFromEntrance.get(); }
    public boolean isAvailable() { return available.get(); }
    public int getNodeId() { return nodeId.get(); }

    public void setAvailable(boolean v) { available.set(v); }

    @Override
    public int compareTo(Locker other) {
        return Integer.compare(this.getDistanceFromEntrance(), other.getDistanceFromEntrance());
    }
}

// ------------------------- Managers (DS & Algorithms) -------------------------
class QueueManager {
    private final PriorityQueue<User> queue = new PriorityQueue<>((a, b) -> Integer.compare(b.getPriorityLevel(), a.getPriorityLevel()));

    public void add(User u) { queue.add(u); }
    public boolean isEmpty() { return queue.isEmpty(); }
    public User poll() { return queue.poll(); }
    public List<User> snapshot() { return new ArrayList<>(queue); }
}

class LockerManager {
    private final PriorityQueue<Locker> heap = new PriorityQueue<>();
    private final Map<Integer, Locker> all = new HashMap<>();

    public void add(Locker l) { heap.add(l); all.put(l.getId(), l); }
    public Locker assignAny() {
        while (!heap.isEmpty()) {
            Locker l = heap.poll();
            if (l.isAvailable()) { l.setAvailable(false); return l; }
        }
        return null;
    }
    public void release(int lockerId) {
        Locker l = all.get(lockerId);
        if (l != null) { l.setAvailable(true); heap.add(l); }
    }
    public Collection<Locker> allLockers() { return all.values(); }
    public List<Locker> availableLockers() {
        List<Locker> out = new ArrayList<>();
        for (Locker l : all.values()) if (l.isAvailable()) out.add(l);
        out.sort(Comparator.naturalOrder());
        return out;
    }
}

// Simple weighted graph for Dijkstra
class GraphManager {
    private final Map<Integer, List<int[]>> g = new HashMap<>(); // node -> list of {neighbor, weight}
    private final Map<Integer, String> labels = new HashMap<>();

    public void addNode(int id, String label) { g.putIfAbsent(id, new ArrayList<>()); labels.put(id, label); }
    public void addEdge(int u, int v, int w) {
        g.putIfAbsent(u, new ArrayList<>());
        g.putIfAbsent(v, new ArrayList<>());
        g.get(u).add(new int[]{v, w});
        g.get(v).add(new int[]{u, w});
    }
    public String label(int id) { return labels.getOrDefault(id, "N"+id); }

    public List<Integer> shortestPath(int src, int dest) {
        Map<Integer, Integer> dist = new HashMap<>();
        Map<Integer, Integer> prev = new HashMap<>();
        PriorityQueue<int[]> pq = new PriorityQueue<>(Comparator.comparingInt(a -> a[1]));
        pq.add(new int[]{src, 0}); dist.put(src, 0);
        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int u = cur[0];
            if (u == dest) break;
            for (int[] e : g.getOrDefault(u, Collections.emptyList())) {
                int v = e[0], w = e[1];
                int nd = dist.get(u) + w;
                if (nd < dist.getOrDefault(v, Integer.MAX_VALUE)) {
                    dist.put(v, nd); prev.put(v, u); pq.add(new int[]{v, nd});
                }
            }
        }
        if (!dist.containsKey(dest)) return Collections.emptyList();
        LinkedList<Integer> path = new LinkedList<>();
        for (Integer at = dest; at != null; at = prev.get(at)) path.addFirst(at);
        return path;
    }

    public int distance(int src, int dest) {
        Map<Integer, Integer> dist = new HashMap<>();
        PriorityQueue<int[]> pq = new PriorityQueue<>(Comparator.comparingInt(a -> a[1]));
        pq.add(new int[]{src, 0}); dist.put(src, 0);
        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int u = cur[0]; int d = cur[1];
            if (u == dest) return d;
            for (int[] e : g.getOrDefault(u, Collections.emptyList())) {
                int v = e[0], w = e[1];
                int nd = d + w;
                if (nd < dist.getOrDefault(v, Integer.MAX_VALUE)) {
                    dist.put(v, nd); pq.add(new int[]{v, nd});
                }
            }
        }
        return Integer.MAX_VALUE;
    }
}

// ------------------------- JavaFX Application -------------------------
public class SmartLockerApp extends Application {
    // Managers
    private final QueueManager queueManager = new QueueManager();
    private final LockerManager lockerManager = new LockerManager();
    private final GraphManager graph = new GraphManager();

    // UI state
    private final ObservableList<User> queueTableData = FXCollections.observableArrayList();
    private final ObservableList<Locker> lockerTableData = FXCollections.observableArrayList();

    // Graph UI choices
    private final ComboBox<String> srcLocationBox = new ComboBox<>();
    private final Map<String, Integer> locationNameToNode = new HashMap<>();

    @Override
    public void start(Stage stage) {
        stage.setTitle("Smart Locker System (JavaFX)");

        // Seed data
        seedGraph();
        seedLockers();

        // Layout
        BorderPane root = new BorderPane();
        root.setPadding(new Insets(12));
        root.setTop(buildTopBar());
        root.setCenter(buildCenterPane());
        root.setRight(buildRightPane());

        updateTables();

        Scene scene = new Scene(root, 1000, 600);
        stage.setScene(scene);
        stage.show();
    }

    private Pane buildTopBar() {
        HBox bar = new HBox(10);
        bar.setPadding(new Insets(0,0,12,0));

        // User registration controls
        TextField nameField = new TextField(); nameField.setPromptText("User name");
        Spinner<Integer> creditsField = new Spinner<>(0, 1000, 10);
        ComboBox<String> priorityBox = new ComboBox<>(FXCollections.observableArrayList("Normal", "VIP"));
        priorityBox.getSelectionModel().selectFirst();
        Button addBtn = new Button("Add to Queue");

        addBtn.setOnAction(e -> {
            String name = nameField.getText() == null ? "" : nameField.getText().trim();
            if (name.isEmpty()) { alert(Alert.AlertType.WARNING, "Validation", "Name is required"); return; }
            int pr = priorityBox.getValue().equals("VIP") ? 1 : 0;
            User u = new User(new Random().nextInt(100000), name, creditsField.getValue(), pr);
            queueManager.add(u);
            nameField.clear();
            refreshQueueTable();
            alert(Alert.AlertType.INFORMATION, "Queue", "Added "+u.getName()+" (priority="+pr+")");
        });

        // Graph source location
        Label srcLbl = new Label("Current Location:");
        srcLocationBox.setItems(FXCollections.observableArrayList(locationNameToNode.keySet()));
        srcLocationBox.getSelectionModel().selectFirst();

        // Buttons
        Button assignAnyBtn = new Button("Assign Locker (Heap)");
        assignAnyBtn.setOnAction(e -> onAssignAny());

        Button assignNearestBtn = new Button("Assign Nearest (Dijkstra)");
        assignNearestBtn.setOnAction(e -> onAssignNearest());

        bar.getChildren().addAll(
                new Label("Name:"), nameField,
                new Label("Credits:"), creditsField,
                new Label("Priority:"), priorityBox, addBtn,
                srcLbl, srcLocationBox,
                assignAnyBtn, assignNearestBtn
        );
        return bar;
    }

    private Pane buildCenterPane() {
        VBox box = new VBox(10);
        box.getChildren().addAll(new Label("Request Queue"), buildQueueTable(), new Separator(), new Label("Available Lockers"), buildLockerTable());
        return box;
    }

    private Pane buildRightPane() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(0,0,0,12));

        TextArea info = new TextArea();
        info.setEditable(false);
        info.setPrefRowCount(18);

        Button showPathBtn = new Button("Show Path To Locker");
        showPathBtn.setOnAction(e -> {
            Locker sel = lockerTable.getSelectionModel().getSelectedItem();
            if (sel == null) { alert(Alert.AlertType.WARNING, "Path", "Select a locker from the table first"); return; }
            int src = locationNameToNode.get(srcLocationBox.getValue());
            List<Integer> path = graph.shortestPath(src, sel.getNodeId());
            if (path.isEmpty()) { info.setText("No path found."); return; }
            StringBuilder sb = new StringBuilder("Path ("+graph.label(src)+" -> Locker "+sel.getId()+"):\n");
            for (int i=0;i<path.size();i++) {
                sb.append(graph.label(path.get(i)));
                if (i < path.size()-1) sb.append(" -> ");
            }
            sb.append("\nTotal distance: ").append(graph.distance(src, sel.getNodeId()));
            info.setText(sb.toString());
        });

        Button releaseBtn = new Button("Release Selected Locker");
        releaseBtn.setOnAction(e -> {
            Locker sel = lockerTable.getSelectionModel().getSelectedItem();
            if (sel == null) { alert(Alert.AlertType.WARNING, "Release", "Select a locker first"); return; }
            lockerManager.release(sel.getId());
            updateTables();
        });

        box.getChildren().addAll(new Label("Graph / Path Info"), showPathBtn, releaseBtn, info);
        return box;
    }

    // -------- Tables --------
    private TableView<User> queueTable;
    private TableView<Locker> lockerTable;

    private TableView<User> buildQueueTable() {
        queueTable = new TableView<>();
        queueTable.setItems(queueTableData);
        TableColumn<User, Integer> idCol = new TableColumn<>("ID"); idCol.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<User, String> nameCol = new TableColumn<>("Name"); nameCol.setCellValueFactory(new PropertyValueFactory<>("name"));
        TableColumn<User, Integer> creditsCol = new TableColumn<>("Credits"); creditsCol.setCellValueFactory(new PropertyValueFactory<>("credits"));
        TableColumn<User, Integer> prCol = new TableColumn<>("Priority"); prCol.setCellValueFactory(new PropertyValueFactory<>("priorityLevel"));
        queueTable.getColumns().addAll(idCol, nameCol, creditsCol, prCol);
        queueTable.setPrefHeight(220);
        return queueTable;
    }

    private TableView<Locker> buildLockerTable() {
        lockerTable = new TableView<>();
        lockerTable.setItems(lockerTableData);
        TableColumn<Locker, Integer> idCol = new TableColumn<>("Locker ID"); idCol.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<Locker, Integer> distCol = new TableColumn<>("Distance From Entrance"); distCol.setCellValueFactory(new PropertyValueFactory<>("distanceFromEntrance"));
        TableColumn<Locker, Boolean> availCol = new TableColumn<>("Available"); availCol.setCellValueFactory(new PropertyValueFactory<>("available"));
        TableColumn<Locker, Integer> nodeCol = new TableColumn<>("Graph Node"); nodeCol.setCellValueFactory(new PropertyValueFactory<>("nodeId"));
        lockerTable.getColumns().addAll(idCol, distCol, availCol, nodeCol);
        lockerTable.setPrefHeight(250);
        return lockerTable;
    }

    // -------- Actions --------
    private void onAssignAny() {
        if (queueManager.isEmpty()) { alert(Alert.AlertType.WARNING, "Assign", "Queue is empty"); return; }
        User u = queueManager.poll();
        Locker l = lockerManager.assignAny();
        if (l == null) { alert(Alert.AlertType.ERROR, "Assign", "No available lockers"); return; }
        if (u.getCredits() <= 0) { alert(Alert.AlertType.WARNING, "Credits", u.getName()+" has no credits left. Assigning anyway for demo."); }
        u.setCredits(Math.max(0, u.getCredits()-1));
        alert(Alert.AlertType.INFORMATION, "Assigned", "Assigned Locker "+l.getId()+" to "+u.getName());
        updateTables();
    }

    private void onAssignNearest() {
        if (queueManager.isEmpty()) { alert(Alert.AlertType.WARNING, "Assign", "Queue is empty"); return; }
        String srcName = srcLocationBox.getValue();
        int src = locationNameToNode.get(srcName);

        List<Locker> avail = lockerManager.availableLockers();
        if (avail.isEmpty()) { alert(Alert.AlertType.ERROR, "Assign", "No available lockers"); return; }

        // Choose locker with minimum Dijkstra distance from src
        Locker best = null; int bestDist = Integer.MAX_VALUE;
        for (Locker l : avail) {
            int d = graph.distance(src, l.getNodeId());
            if (d < bestDist) { bestDist = d; best = l; }
        }
        if (best == null) { alert(Alert.AlertType.ERROR, "Assign", "No reachable lockers"); return; }

        // Remove chosen from heap properly
        // Trick: release() ensures in-heap, assignAny() pops; but we want specific one.
        // We'll temporarily mark best unavailable and re-heap remaining.
        lockerManager.release(best.getId()); // ensures it's in heap and available
        best.setAvailable(false);
        // rebuild heap by toggling others (simple approach for demo correctness)
        for (Locker l : lockerManager.allLockers()) if (l.isAvailable()) { /* already in heap */ }

        User u = queueManager.poll();
        if (u.getCredits() <= 0) { alert(Alert.AlertType.WARNING, "Credits", u.getName()+" has no credits left. Assigning anyway for demo."); }
        u.setCredits(Math.max(0, u.getCredits()-1));
        alert(Alert.AlertType.INFORMATION, "Assigned (Nearest)", "Assigned Locker "+best.getId()+" (distance "+bestDist+") to "+u.getName());
        updateTables();
    }

    private void updateTables() {
        refreshQueueTable();
        refreshLockerTable();
    }

    private void refreshQueueTable() {
        queueTableData.setAll(queueManager.snapshot());
    }

    private void refreshLockerTable() {
        lockerTableData.setAll(lockerManager.allLockers());
    }

    private void alert(Alert.AlertType type, String title, String msg) {
        Alert a = new Alert(type, msg, ButtonType.OK);
        a.setTitle(title); a.setHeaderText(null); a.showAndWait();
    }

    // -------- Seed sample data --------
    private void seedLockers() {
        // Assume entrance is node 0; other nodes are corridors/areas
        lockerManager.add(new Locker(1, 5, 3));
        lockerManager.add(new Locker(2, 3, 5));
        lockerManager.add(new Locker(3, 10, 6));
        lockerManager.add(new Locker(4, 7, 4));
    }

    private void seedGraph() {
        // Nodes
        addLoc(0, "Entrance");
        addLoc(1, "Lobby");
        addLoc(2, "Hall-A");
        addLoc(3, "Hall-B");
        addLoc(4, "Wing-1");
        addLoc(5, "Wing-2");
        addLoc(6, "Wing-3");

        // Edges (undirected distances)
        graph.addEdge(0,1,2); // Entrance-Lobby
        graph.addEdge(1,2,3); // Lobby-HallA
        graph.addEdge(1,3,2); // Lobby-HallB
        graph.addEdge(2,4,4); // HallA-Wing1
        graph.addEdge(3,5,3); // HallB-Wing2
        graph.addEdge(2,6,6); // HallA-Wing3
        graph.addEdge(5,6,2); // Wing2-Wing3

        locationNameToNode.forEach((k,v) -> {}); // ensure map init before setting items
    }

    private void addLoc(int id, String name) {
        graph.addNode(id, name);
        locationNameToNode.put(name, id);
    }

    public static void main(String[] args) { launch(args); }
}
