import "./components.css";

export function SplPanelPreview({ spl }: { spl: string }) {
  return (
    <div className="spl-preview">
      <span>Splunky used:</span>
      <code className="spl-preview__code">{spl}</code>
      <button type="button" className="btn-link" disabled aria-label="View full SPL (v2)">
        View full
      </button>
    </div>
  );
}
