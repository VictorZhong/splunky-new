import "./ViewSelector.css";

export type ResultsView = "list" | "timeline" | "heatmap" | "call-chain";

interface Props {
  active: ResultsView;
  onChange: (next: ResultsView) => void;
}

const ITEMS: { id: ResultsView; icon: string; label: string; preview?: boolean }[] = [
  { id: "list", icon: "ti-list", label: "List" },
  { id: "timeline", icon: "ti-chart-histogram", label: "Timeline" },
  { id: "heatmap", icon: "ti-flame", label: "Service heatmap" },
  { id: "call-chain", icon: "ti-affiliate", label: "Call chain", preview: true },
];

export function ViewSelector({ active, onChange }: Props) {
  return (
    <div className="view-selector" role="tablist" aria-label="Result view">
      {ITEMS.map((item) => {
        const selected = item.id === active;
        return (
          <button
            key={item.id}
            type="button"
            role="tab"
            aria-selected={selected}
            className={`view-selector__item${selected ? " view-selector__item--active" : ""}${
              item.preview ? " view-selector__item--preview" : ""
            }`}
            onClick={() => onChange(item.id)}
          >
            <i className={`ti ${item.icon}`} aria-hidden="true" />
            <span>{item.label}</span>
            {item.preview && <span className="dot" aria-label="Preview" />}
          </button>
        );
      })}
    </div>
  );
}
