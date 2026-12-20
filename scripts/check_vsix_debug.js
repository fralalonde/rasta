'use strict';

// Verifies the VS Code extension debug contribution and provider wiring without an IDE.
const assert = require('assert');
const Module = require('module');
const path = require('path');
const checked = { providers: [], descriptors: [], warnings: [] };
const fakeEditor = {
  document: {
    languageId: 'rasta',
    uri: { fsPath: '/tmp/rasta-debug-main.rasta' }
  }
};
const vscode = {
  window: {
    activeTextEditor: fakeEditor,
    showWarningMessage(message) {
      checked.warnings.push(message);
    }
  },
  workspace: {
    workspaceFolders: [{ uri: { fsPath: '/tmp/rasta-vsix-test-workspace' } }],
    getConfiguration() {
      return { get(key, fallback) { return fallback; } };
    }
  },
  debug: {
    registerDebugConfigurationProvider(type, provider) {
      checked.providers.push({ type, provider });
      return { dispose() {} };
    },
    registerDebugAdapterDescriptorFactory(type, factory) {
      checked.descriptors.push({ type, factory });
      return { dispose() {} };
    }
  },
  DebugAdapterExecutable: class DebugAdapterExecutable {
    constructor(command, args, options) {
      this.command = command;
      this.args = args;
      this.options = options;
    }
  }
};
const originalLoad = Module._load;
Module._load = function load(request, parent, isMain) {
  if (request === 'vscode') {
    return vscode;
  }
  return originalLoad.call(this, request, parent, isMain);
};
const extension = require(path.join(__dirname, '..', 'rasta-vscode', 'extension.js'));
const context = { subscriptions: [] };
extension.registerDebugSupport(context, { appendLine() {} });
assert.strictEqual(checked.providers.length, 1);
assert.strictEqual(checked.providers[0].type, 'rasta');
const provider = checked.providers[0].provider;
const empty = provider.resolveDebugConfiguration({}, {});
assert.strictEqual(empty.type, 'rasta');
assert.strictEqual(empty.request, 'launch');
assert.strictEqual(empty.program, '/tmp/rasta-debug-main.rasta');
assert.strictEqual(empty.stopOnEntry, true);
assert.strictEqual(empty.stopOnPanic, true);
assert.strictEqual(empty.stopOnErr, false);
const substituted = provider.resolveDebugConfigurationWithSubstitutedVariables(
  {}, { ...empty, program: '/tmp/rasta-debug-main.rasta' });
assert.strictEqual(substituted.program, '/tmp/rasta-debug-main.rasta');
assert.strictEqual(
  provider.resolveDebugConfigurationWithSubstitutedVariables({}, { ...empty, program: '${file}' }),
  undefined);
assert.strictEqual(checked.descriptors.length, 1);
assert.strictEqual(checked.descriptors[0].type, 'rasta');
const descriptor = checked.descriptors[0].factory.createDebugAdapterDescriptor({});
assert.strictEqual(descriptor.command, 'jah');
assert.deepStrictEqual(descriptor.args, ['debug']);
assert.strictEqual(descriptor.options.cwd, '/tmp/rasta-vsix-test-workspace');
const pkg = require(path.join(__dirname, '..', 'rasta-vscode', 'package.json'));
assert.strictEqual(pkg.contributes.debuggers[0].type, 'rasta');
assert.ok(pkg.contributes.configuration.properties['rasta.debug.command']);
console.log('vsix-debug: rasta provider, launch defaults, and jah debug descriptor ok');
