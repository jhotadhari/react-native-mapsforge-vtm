const path = require('path');
const { getDefaultConfig } = require('@react-native/metro-config');
const { withMetroConfig } = require('react-native-monorepo-config');

const root = path.resolve(__dirname, '..');

/**
 * Metro configuration
 * https://facebook.github.io/metro/docs/configuration
 *
 * @type {import('metro-config').MetroConfig}
 */
const config = withMetroConfig(getDefaultConfig(__dirname), {
  root,
  dirname: __dirname,
});

// Other checkouts of this repository. Anchored, so Metro still works inside of one.
const worktrees = path.join(root, '.claude', 'worktrees') + path.sep;
const worktreesPattern = new RegExp(
  '^' + worktrees.replace(/[\\^$.*+?()[\]{}|]/g, '\\$&')
);
config.resolver.blockList = [
  config.resolver.blockList,
  worktreesPattern,
].flat();

module.exports = config;
