import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import "./ViewSelector.css";
const ITEMS = [
    { id: "list", icon: "ti-list", label: "List" },
    { id: "timeline", icon: "ti-chart-histogram", label: "Timeline" },
    { id: "heatmap", icon: "ti-flame", label: "Service heatmap" },
    { id: "call-chain", icon: "ti-affiliate", label: "Call chain", preview: true },
];
export function ViewSelector({ active, onChange }) {
    return (_jsx("div", { className: "view-selector", role: "tablist", "aria-label": "Result view", children: ITEMS.map((item) => {
            const selected = item.id === active;
            return (_jsxs("button", { type: "button", role: "tab", "aria-selected": selected, className: `view-selector__item${selected ? " view-selector__item--active" : ""}${item.preview ? " view-selector__item--preview" : ""}`, onClick: () => onChange(item.id), children: [_jsx("i", { className: `ti ${item.icon}`, "aria-hidden": "true" }), _jsx("span", { children: item.label }), item.preview && _jsx("span", { className: "dot", "aria-label": "Preview" })] }, item.id));
        }) }));
}
