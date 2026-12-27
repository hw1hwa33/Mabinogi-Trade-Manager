package mabitrade;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.List;

final class MaterialPlanPanel extends JPanel {
    private final StateManager state;
    private final JSpinner weeks = new JSpinner(new SpinnerNumberModel(1, 1, 26, 1));
    private final PlanModel model = new PlanModel();
    private final JLabel status = Style.label("", 12, false, Style.MUTED);

    MaterialPlanPanel(StateManager state) {
        super(new BorderLayout(0, 10));
        this.state = state;
        setBackground(Style.BG);
        setPreferredSize(new Dimension(545, 440));
        JPanel header = Style.panel(new BorderLayout(0, 5), Style.BG);
        JPanel controls = Style.panel(new FlowLayout(FlowLayout.LEFT, 8, 0), Style.BG);
        controls.add(Style.label("준비 기간", 14, true, Style.INK));
        weeks.setName("plan-weeks");
        weeks.setFont(Style.font(14, false));
        controls.add(weeks);
        controls.add(Style.label("주 (1~26주)", 13, false, Style.MUTED));
        JButton copy = Style.button("계획 재료 복사", true);
        copy.addActionListener(e -> copyPlan());
        controls.add(copy);
        header.add(controls, BorderLayout.NORTH);
        JPanel notes = Style.panel(new GridLayout(3, 1, 0, 3), Style.BG);
        notes.add(Style.label("선택한 교역 수량으로 계산합니다. 확보 체크는 반영하지 않습니다.", 12, false, Style.MUTED));
        notes.add(Style.label("1~5티어: 현재 구성 유지 가정 / 6티어: 이번 주만 반영", 12, false, Style.MUTED));
        notes.add(Style.label("이후 월별 6티어는 변경될 수 있으므로 계획에서 제외합니다.", 12, false, Style.GOLD));
        header.add(notes, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);
        JTable table = new JTable(model);
        table.setName("plan-table");
        table.setFont(Style.font(13, false));
        table.setRowHeight(27);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setFont(Style.font(12, true));
        table.getTableHeader().setBackground(Style.PALE);
        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        for (int i=1; i<4; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(100);
            DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
            renderer.setHorizontalAlignment(SwingConstants.RIGHT);
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        table.getTableHeader().setPreferredSize(new Dimension(1, 28));
        add(scroll, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        weeks.addChangeListener(e -> refresh());
        refresh();
    }

    private void refresh() {
        model.rows = state.planTotals((Integer)weeks.getValue());
        model.fireTableDataChanged();
        boolean stale = state.items().stream().anyMatch(i -> i.tier()==6 && !state.rotationIsCurrent(i));
        status.setText(stale ? "6티어 데이터가 만료되어 계획에서 제외했습니다." : "계획 재료 " + model.rows.size() + "종 · 주간 체크와 독립");
    }

    private void copyPlan() {
        try {
            weeks.commitEdit();
            refresh();
            String text = planText((Integer)weeks.getValue(), model.rows);
            if (model.rows.isEmpty()) { status.setText("복사할 계획 재료가 없습니다."); return; }
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            status.setText("계획 재료를 복사했습니다.");
        } catch (java.text.ParseException e) {
            status.setText("1~26 사이의 주차를 입력하세요.");
        } catch (IllegalStateException | HeadlessException e) {
            status.setText("클립보드를 사용할 수 없습니다.");
        }
    }

    static String planText(int weeks, List<StateManager.PlanMaterial> rows) {
        StringBuilder text = new StringBuilder(weeks + "주치 준비 재료 (1~5티어, 현재 구성 기준)\n");
        for (StateManager.PlanMaterial m : rows) if (m.fixed() > 0)
            text.append(m.name()).append(' ').append(m.fixed()).append("개\n");
        text.append("\n6티어 (이번 주만, 확인된 데이터 기준)\n");
        for (StateManager.PlanMaterial m : rows) if (m.monthly() > 0)
            text.append(m.name()).append(' ').append(m.monthly()).append("개\n");
        return text.toString();
    }

    private static final class PlanModel extends AbstractTableModel {
        List<StateManager.PlanMaterial> rows = List.of();
        private final String[] columns = {"재료", "1~5티어", "6티어 1주", "합계"};
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return columns.length; }
        public String getColumnName(int i) { return columns[i]; }
        public Class<?> getColumnClass(int c) { return c==0 ? String.class : Integer.class; }
        public Object getValueAt(int r, int c) {
            StateManager.PlanMaterial m = rows.get(r);
            return switch(c) { case 0 -> m.name(); case 1 -> m.fixed(); case 2 -> m.monthly(); default -> m.total(); };
        }
    }
}
