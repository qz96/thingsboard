const forwardUrl = "http://localhost:9090";
const wsForwardUrl = "ws://localhost:9090";
const ruleNodeUiforwardUrl = forwardUrl;
const PROXY_CONFIG = {
  "/api": { "target": forwardUrl, "secure": false },
  "/static/rulenode": { "target": ruleNodeUiforwardUrl, "secure": false },
  "/static/widgets": { "target": forwardUrl, "secure": false },
  "/ws": { "target": wsForwardUrl, "secure": false, "ws": true }
};
module.exports = PROXY_CONFIG;
