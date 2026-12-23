// The picker above the table. Without JavaScript the table does the same job.
const versions = JSON.parse(document.getElementById('data').textContent);
const form = document.querySelector('.pick'), result = form.querySelector('.result');
const names = { fabric: 'Fabric', quilt: 'Quilt', neoforge: 'NeoForge', forge: 'Forge' };
for (const v of versions) form.mc.add(new Option(v.mc, v.mc));

function show() {
  const v = versions.find(x => x.mc === form.mc.value);
  for (const r of form.elements.loader) r.disabled = !v.links[r.value];
  if (!v.links[form.elements.loader.value]) form.elements.loader.value = Object.keys(v.links)[0];
  const loader = form.elements.loader.value, link = v.links[loader];
  result.replaceChildren();
  if (link.online) {
    const a = document.createElement('a');
    a.className = 'button'; a.href = link.url; a.download = ''; a.textContent = `Download for ${names[loader]} ${v.mc}`;
    result.append(a);
  } else result.append(`The file for ${names[loader]} ${v.mc} isn't online yet.`);
}
form.addEventListener('change', show);
form.addEventListener('submit', e => e.preventDefault());
form.hidden = false;
show();
