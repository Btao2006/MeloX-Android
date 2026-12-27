import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import Ajv2020 from 'ajv/dist/2020.js';

const fixture = JSON.parse(readFileSync(new URL('./fixtures/wire-cases.json', import.meta.url)));
const schema = JSON.parse(readFileSync(new URL('../schema/protocol-v1.schema.json', import.meta.url)));
const models = fixture.models;
const page = item => ({items:[structuredClone(item)], page:1, pageSize:10, total:1, hasMore:false});
const values = {...models, searchPage:page(models.track), favoriteTracksPage:page(models.track), playlistPage:page(models.playlist), albumPage:page(models.album),
  artistPage:page(models.artist), rankingPage:page(models.ranking),
  playlistDetail:{summary:models.playlist,tracks:page(models.track),memberIds:["member/1"]}, albumDetail:{summary:models.album,tracks:page(models.track)},
  artistDetail:{summary:models.artist,tracks:page(models.track)},
  homeFeed:{recommendedPlaylists:[models.playlist],newSongs:[models.track],rankings:[models.ranking]},
  accountSummary:models.account, authenticationStatus:{type:'signedIn',account:models.account}, favoriteState:true,writeAcknowledgement:null};

function* leaves(value, path=[]) {
  if (value === null || typeof value !== 'object') { yield [path,value]; return; }
  for (const [key, child] of Object.entries(value)) {
    yield [[...path,key],child];
    if (child && typeof child === 'object') yield* leavesChildren(child,[...path,key]);
  }
}
function* leavesChildren(value,path) {
  for (const [key,child] of Object.entries(value)) {
    yield [[...path,key],child];
    if (child && typeof child === 'object') yield* leavesChildren(child,[...path,key]);
  }
}
const kind = value => value === null ? 'null' : Array.isArray(value) ? 'array' : typeof value;
test('every declared method and populated response field rejects wrong JSON types', () => {
  const ajv = new Ajv2020({strict:false}); ajv.addSchema(schema);
  for (const [method,def] of Object.entries(fixture.methods)) {
    const validate = ajv.compile({$ref:`${schema.$id}#/$defs/${def}`});
    assert.ok(validate(values[def]), `${method}: ${JSON.stringify(validate.errors)}`);
    for (const [path,original] of leaves(values[def])) {
      for (const wrong of [null,'wrong',123,true,{},[]]) {
        if (kind(wrong) === kind(original)) continue;
        const mutated=structuredClone(values[def]);
        let target=mutated;
        for (const key of path.slice(0,-1)) target=target[key];
        if (!path.length) { assert.equal(validate(wrong),false,method); continue; }
        target[path.at(-1)]=wrong;
        assert.equal(validate(mutated),false,`${method}.${path.join('.')}: ${kind(wrong)}`);
      }
    }
  }
});

test('fixture covers exactly all capability-required method names', () => {
  const manifestSchema = JSON.parse(readFileSync(new URL('../schema/manifest.schema.json', import.meta.url)));
  assert.deepEqual([...new Set(Object.values(manifestSchema['x-capability-methods']).flat())].sort(),Object.keys(fixture.methods).sort());
});


test('read-only favorite tracks declare no write or history methods and keep v1 compat', () => {
  const methods = JSON.parse(readFileSync(new URL('../schema/manifest.schema.json', import.meta.url)))['x-capability-methods'];
  assert.deepEqual(methods.favoriteTracksRead, ['favoriteTracksPage']);
  assert.deepEqual(methods.favorites, ['isFavorite','setFavorite']);
  assert.deepEqual(methods.libraryHistory, ['favoriteTrackIds','recentTracks']);
  const ajv = new Ajv2020({strict:false}); ajv.addSchema(schema);
  const validate = ajv.compile({$ref:`${schema.$id}#/$defs/favoriteTracksPage`});
  assert.ok(validate({items:[], page:1, pageSize:100, total:0, hasMore:false}));
  assert.ok(!validate({items:[], page:101, pageSize:1, hasMore:false}));
  assert.ok(!validate({items:[], page:1, pageSize:101, hasMore:false}));
});


test('catalog search manifest adds only typed search; old packages remain valid', () => {
  const {legacy, candidate, methods} = JSON.parse(readFileSync(new URL('./fixtures/catalog-search-manifests.json', import.meta.url)));
  const manifest = JSON.parse(readFileSync(new URL('../schema/manifest.schema.json', import.meta.url)));
  const validate = new Ajv2020({strict:false}).compile(manifest);
  assert.ok(validate(legacy), JSON.stringify(validate.errors));
  assert.ok(validate(candidate), JSON.stringify(validate.errors));
  assert.deepEqual(candidate.capabilities, [...legacy.capabilities, 'catalogSearch']);
  assert.deepEqual(candidate.networkDomains, legacy.networkDomains);
  assert.deepEqual(manifest['x-capability-methods'].catalogSearch, methods);
  assert.deepEqual(methods.map(name => fixture.methods[name]), ['playlistPage', 'albumPage', 'artistPage']);
  assert.deepEqual(manifest['x-capability-methods'].playlists, ['playlists', 'searchPlaylists', 'playlistDetail']);
  assert.deepEqual(manifest['x-capability-methods'].albums, ['searchAlbums', 'albumDetail']);
  assert.deepEqual(manifest['x-capability-methods'].artists, ['searchArtists', 'artistDetail']);
  const previous = structuredClone(manifest);
  previous.properties.capabilities.items.enum = previous.properties.capabilities.items.enum.filter(name => name !== 'catalogSearch');
  const validatePrevious = new Ajv2020({strict:false}).compile(previous);
  assert.ok(validatePrevious(legacy));
  assert.equal(validatePrevious(candidate), false);
});
