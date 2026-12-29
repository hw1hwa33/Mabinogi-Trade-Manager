package mabitrade;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.*;
import java.util.List;

public final class TabContentPanel extends JPanel {
    private final List<ItemCard> cards = new ArrayList<>();
    private final CardGrid grid = new CardGrid();
    private final Component filler = Box.createGlue();
    private int columns;
    private boolean excluded;
    private final JLabel info = Style.label("",13,false,Style.MUTED);
    private final List<TradeItem> items;
    private final StateManager state;

    TabContentPanel(String region, List<TradeItem> items, StateManager state, Runnable changed) {
        super(new BorderLayout(0,7));this.items=items;this.state=state;
        setBackground(Style.BG);
        JPanel heading=Style.panel(new BorderLayout(),Style.BG);
        heading.add(Style.label(region+" 교역소",20,true,Style.INK),BorderLayout.WEST);
        heading.add(info,BorderLayout.EAST);
        add(heading,BorderLayout.NORTH);
        for (TradeItem item : items) {
            ItemCard card = new ItemCard(item, state, changed);
            cards.add(card);
            grid.add(card);
        }
        grid.add(filler);
        setColumns(2);
        JScrollPane scroll=new JScrollPane(grid);
        scroll.setBorder(null);scroll.getViewport().setBackground(Style.BG);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll,BorderLayout.CENTER);refresh();
    }
    void setColumns(int count) {
        if (columns == count && excluded == state.excludeLowTiers()) return;
        columns = count;
        excluded = state.excludeLowTiers();
        relayout();
    }
    private void relayout() {
        GridBagLayout layout = (GridBagLayout) grid.getLayout();
        int visibleIndex = 0;
        for (ItemCard card : cards) {
            boolean visible = !state.tierExcluded(card.item);
            card.setVisible(visible);
            if (!visible) continue;
            int i = visibleIndex++;
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = i % columns;
            g.gridy = i / columns;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.NORTHWEST;
            g.insets = new Insets(0, g.gridx == 0 ? 0 : 5, 7, g.gridx == columns - 1 ? 0 : 5);
            layout.setConstraints(card, g);
        }
        GridBagConstraints space = new GridBagConstraints();
        space.gridx = 0;
        space.gridy = (visibleIndex + columns - 1) / columns;
        space.gridwidth = columns;
        space.weightx = 1;
        space.weighty = 1;
        space.fill = GridBagConstraints.BOTH;
        layout.setConstraints(filler, space);
        grid.revalidate();
        grid.repaint();
    }

    // The viewport determines the width; height grows naturally with the cards.
    private static final class CardGrid extends JPanel implements Scrollable {
        CardGrid() {
            super(new GridBagLayout());
            setName("trade-grid");
            setBackground(Style.BG);
        }

        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return Math.max(16, visible.height - 16); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    void refresh() {
        setColumns(columns);
        int count=items.stream().mapToInt(state::plannedExchange).sum();
        int complete=(int)items.stream().filter(state::complete).count();
        info.setText((state.planning()?"준비 교환 ":"교환 ")+count+"개  ·  "+complete+" / "+items.stream().filter(i->!state.tierExcluded(i)).count()+" 품목 확보 완료");
        cards.stream().filter(Component::isVisible).forEach(ItemCard::refresh);
        revalidate();repaint();
    }

    void revealMaterial(TradeItem item,String materialName){
        for(ItemCard card:cards) card.highlight(null);
        for(ItemCard card:cards) if(card.item.id().equals(item.id())&&!state.tierExcluded(card.item)){
            card.highlight(materialName);
            // Selecting a tab and expanding a card may require a fresh layout pass.
            SwingUtilities.invokeLater(()->{
                grid.revalidate();
                grid.scrollRectToVisible(card.getBounds());
            });
            break;
        }
    }

    private static final class ItemCard extends JPanel {
        private final TradeItem item;
        private final StateManager state;
        private final JSpinner target;
        private final JPanel materialPanel;
        private final JLabel status=Style.label("",12,true,Style.TEAL);
        private final JButton disclosure=Style.button("재료 접기",false);
        private final List<JCheckBox> materialChecks=new ArrayList<>();
        private final List<JLabel> quantityLabels=new ArrayList<>();
        private final List<JPanel> materialRows=new ArrayList<>();
        private boolean updating,expanded=true,prevComplete,prevActive=true;

        ItemCard(TradeItem item,StateManager state,Runnable changed) {
            super(new BorderLayout(0,4));this.item=item;this.state=state;
            setName("trade-card");
            setBackground(Style.WHITE);setBorder(Style.cardBorder());

            JPanel heading=Style.panel(new BorderLayout(8,0),Style.WHITE);
            TradeIconProvider.Loaded loadedIcon=TradeIconProvider.load(item);
            JLabel icon=new JLabel(loadedIcon.icon());
            icon.setName("trade-icon");
            icon.setPreferredSize(new Dimension(TradeIconProvider.SIZE,TradeIconProvider.SIZE));
            icon.setToolTipText(item.name()+" · "+(loadedIcon.source()==TradeIconProvider.Source.EXTERNAL?"사용자 이미지":"기본 설명용 아이콘"));
            heading.add(icon,BorderLayout.WEST);
            JPanel names=Style.panel(new BorderLayout(0,2),Style.WHITE);
            JLabel tier=Style.label("T"+item.tier()+(item.tier()==6 ? "  ·  "+item.rotationMonth()+" 월별 품목":""),11,true,
                    item.tier()==6?Style.GOLD:Style.TEAL);
            JLabel name=Style.label(item.name(),16,true,Style.INK);
            names.add(tier,BorderLayout.NORTH);names.add(name,BorderLayout.CENTER);
            heading.add(names,BorderLayout.CENTER);
            JPanel plan=Style.panel(new FlowLayout(FlowLayout.RIGHT,5,2),Style.WHITE);
            plan.add(Style.label("교환",12,false,Style.MUTED));
            target=new JSpinner(new SpinnerNumberModel(state.target(item),0,item.weeklyLimit(),1));
            target.setName("weekly-target");
            target.setToolTipText("1인당 주간 교환 수량 (주간 한도)");
            target.setFont(Style.font(14,true));target.setPreferredSize(new Dimension(62,28));
            JSpinner.DefaultEditor editor=(JSpinner.DefaultEditor)target.getEditor();
            editor.getTextField().setHorizontalAlignment(JTextField.CENTER);
            plan.add(target);plan.add(Style.label("/ "+item.weeklyLimit(),12,false,Style.MUTED));
            heading.add(plan,BorderLayout.EAST);
            add(heading,BorderLayout.NORTH);

            JPanel middle=Style.panel(new BorderLayout(0,3),Style.WHITE);
            JSeparator separator=new JSeparator();separator.setForeground(Style.LINE);
            middle.add(separator,BorderLayout.NORTH);
            materialPanel=Style.panel(new GridLayout(0,1,0,1),Style.WHITE);
            for(TradeItem.Material material:item.materials()){
                JPanel row=Style.panel(new BorderLayout(4,0),Style.WHITE);
                JCheckBox check=Style.check(material.name());
                check.setToolTipText("이 품목에 필요한 "+material.name()+" 전량 확보 여부");
                JLabel quantity=Style.label("",13,true,Style.INK);
                quantity.setName("required-"+material.name());
                quantity.setHorizontalAlignment(SwingConstants.RIGHT);
                row.add(check,BorderLayout.CENTER);row.add(quantity,BorderLayout.EAST);
                materialChecks.add(check);quantityLabels.add(quantity);materialRows.add(row);materialPanel.add(row);
                check.addActionListener(e->{
                    state.setChecked(item, material, check.isSelected());
                    changed.run();
                });
            }
            middle.add(materialPanel,BorderLayout.CENTER);
            add(middle,BorderLayout.CENTER);

            JPanel footer=Style.panel(new BorderLayout(8,0),Style.WHITE);
            footer.add(status,BorderLayout.CENTER);
            disclosure.setFont(Style.font(11,false));
            disclosure.setBorder(new EmptyBorder(2,6,2,6));
            disclosure.addActionListener(e->{expanded=!expanded;updateDisclosure();});
            footer.add(disclosure,BorderLayout.EAST);
            add(footer,BorderLayout.SOUTH);

            target.addChangeListener(e->{
                if(!updating){state.setTarget(item,(Integer) target.getValue());changed.run();}
            });
            refresh();
        }

        void refresh(){
            updating=true;
            try {
                int count=state.target(item);
                target.setValue(count);
                boolean complete=state.complete(item), active=state.plannedExchange(item)>0;
                boolean unavailable=state.planning()&&item.tier()==6&&!state.rotationIsCurrent(item);
                int done=0;
                for(int j=0;j<item.materials().size();j++){
                    TradeItem.Material m=item.materials().get(j);
                    boolean selected=state.checked(item,m);
                    materialChecks.get(j).setSelected(selected);
                    materialChecks.get(j).setEnabled(active);
                    materialChecks.get(j).setForeground(selected?Style.MUTED:Style.INK);
                    quantityLabels.get(j).setText(state.required(item,m)+"개");
                    materialChecks.get(j).setToolTipText((state.planning()&&item.tier()!=6?state.preparationWeeks()+"주":"이번 주")+" × "+state.preparationPeople()+"명 필요 "+state.required(item,m)+"개 / 확보 "+state.acquired(item,m)+"개");
                    quantityLabels.get(j).setForeground(selected?Style.TEAL:Style.INK);
                    if(selected) done++;
                }
                if (!active || (complete && !prevComplete)) expanded = false;
                else if (!complete && (prevComplete || !prevActive)) expanded = true;
                prevActive=active;prevComplete=complete;
                status.setText(unavailable?"6티어 갱신 필요":!active?"선택 제외":complete?"확보 완료":"재료 "+done+" / "+item.materials().size()+" 확보");
                status.setForeground(complete?Style.TEAL:Style.MUTED);
                updateDisclosure();
            } finally { updating=false; }
        }
        void highlight(String materialName){
            for(int i=0;i<materialRows.size();i++){
                boolean match=item.materials().get(i).name().equals(materialName);
                materialRows.get(i).setBackground(match?Style.GOLD_BG:Style.WHITE);
                if(match){
                    expanded=true;
                    materialChecks.get(i).requestFocusInWindow();
                }
            }
            updateDisclosure();
        }
        private void updateDisclosure(){
            materialPanel.setVisible(expanded);
            disclosure.setText(expanded?"재료 접기":"재료 펼치기");
            revalidate();repaint();
        }
    }
}
