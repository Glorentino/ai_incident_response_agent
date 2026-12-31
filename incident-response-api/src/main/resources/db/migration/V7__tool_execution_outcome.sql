-- Which MCP server ran each tool call, how the call ended, and what the agent was told when it failed
ALTER TABLE tool_executions ADD COLUMN server VARCHAR(50);
ALTER TABLE tool_executions ADD COLUMN error TEXT;

-- Rows from before this column can only have been recorded calls that returned, so they count as succeeded.
-- The default is dropped again so that every new row must say how its call ended.
ALTER TABLE tool_executions ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'SUCCEEDED';
ALTER TABLE tool_executions ALTER COLUMN status DROP DEFAULT;
