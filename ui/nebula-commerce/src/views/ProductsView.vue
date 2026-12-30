<template>
  <div class="space-y-4">
    <div class="flex items-center justify-between">
      <div class="flex items-center gap-3">
        <el-input
          v-model="keyword"
          placeholder="搜索商品名称..."
          clearable
          style="width: 240px"
          @keyup.enter="loadProducts"
        />
        <el-select v-model="category" placeholder="全部类目" clearable style="width: 160px" @change="loadProducts">
          <el-option label="美妆护肤" value="beauty" />
          <el-option label="服饰穿搭" value="fashion" />
          <el-option label="3C 数码" value="digital_3c" />
          <el-option label="食品饮料" value="food" />
          <el-option label="家居日用" value="home" />
          <el-option label="通用类目" value="general" />
        </el-select>
        <el-button @click="loadProducts">刷新</el-button>
      </div>
      <el-button type="primary" @click="openCreate">新建商品 SKU</el-button>
    </div>

    <el-table :data="products" v-loading="loading" border stripe>
      <el-table-column label="主锁形参考图" width="110">
        <template #default="{ row }">
          <el-image
            v-if="row.primaryImageUrl"
            :src="row.primaryImageUrl"
            fit="cover"
            class="w-16 h-16 rounded border border-slate-200"
          />
          <el-tag v-else size="small" type="info">未绑定</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="name" label="商品名称" min-width="180" />
      <el-table-column prop="skuCode" label="SKU 编码" width="130" />
      <el-table-column prop="category" label="类目" width="110" />
      <el-table-column prop="targetAudience" label="目标人群" min-width="160" show-overflow-tooltip />
      <el-table-column prop="priceOffer" label="价格/促销利益点" min-width="180" show-overflow-tooltip />
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openAssets(row)">锁形图集</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="removeProduct(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="formVisible" :title="form.id ? '编辑商品' : '新建商品 SKU'" width="560px">
      <el-form :model="form" label-width="110px">
        <el-form-item label="商品名称" required>
          <el-input v-model="form.name" placeholder="例如：极光修护精华液 30ml" />
        </el-form-item>
        <el-form-item label="SKU 编码">
          <el-input v-model="form.skuCode" placeholder="可选，用于对接商家商品库" />
        </el-form-item>
        <el-form-item label="所属类目">
          <el-select v-model="form.category" class="w-full">
            <el-option label="美妆护肤" value="beauty" />
            <el-option label="服饰穿搭" value="fashion" />
            <el-option label="3C 数码" value="digital_3c" />
            <el-option label="食品饮料" value="food" />
            <el-option label="家居日用" value="home" />
            <el-option label="通用类目" value="general" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标人群">
          <el-input v-model="form.targetAudience" placeholder="例如：25-35 岁熬夜暗沉肌都市女性" />
        </el-form-item>
        <el-form-item label="促销利益点">
          <el-input v-model="form.priceOffer" placeholder="例如：限时拍 1 发 2，加赠同款旅行装" />
        </el-form-item>
        <el-form-item label="主锁形图 URL">
          <el-input v-model="form.primaryImageUrl" placeholder="输入 MinIO 商品实拍白底图直链" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveProduct">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="assetDrawerVisible" :title="`商品锁形图集 · ${activeProduct?.name || ''}`" size="460px">
      <div class="space-y-4">
        <el-form :model="assetForm" label-width="92px" size="small">
          <el-form-item label="视角角色">
            <el-select v-model="assetForm.assetRole" class="w-full">
              <el-option label="正面白底主图" value="white_bg_front" />
              <el-option label="透明底抠图" value="transparent_png" />
              <el-option label="侧面轮廓图" value="side_angle" />
              <el-option label="材质细节特写" value="detail_texture" />
              <el-option label="包装盒实拍" value="packaging" />
            </el-select>
          </el-form-item>
          <el-form-item label="图片直链">
            <el-input v-model="assetForm.imageUrl" placeholder="粘贴商品高清实拍图 URL" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="addAsset">添加到商品锁形库</el-button>
          </el-form-item>
        </el-form>

        <div class="grid grid-cols-2 gap-3">
          <el-card v-for="item in assets" :key="String(item.id)" shadow="never" class="border border-slate-200">
            <el-image :src="item.imageUrl" fit="cover" class="w-full h-36 rounded" />
            <div class="mt-2 flex items-center justify-between text-xs">
              <el-tag size="small" :type="item.isPrimary === 1 ? 'success' : 'info'">
                {{ item.isPrimary === 1 ? '主锁形图' : item.assetRole }}
              </el-tag>
              <el-button
                v-if="item.isPrimary !== 1 && item.id"
                link
                type="primary"
                size="small"
                @click="setPrimary(item.id)"
              >
                设为主图
              </el-button>
            </div>
          </el-card>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { commerceApi, type EcomProduct, type EcomProductAsset } from '../api/commerce'

const loading = ref(false)
const saving = ref(false)
const keyword = ref('')
const category = ref('')
const products = ref<EcomProduct[]>([])

const formVisible = ref(false)
const form = reactive<EcomProduct>({
  name: '',
  skuCode: '',
  category: 'general',
  targetAudience: '',
  priceOffer: '',
  primaryImageUrl: '',
})

const assetDrawerVisible = ref(false)
const activeProduct = ref<EcomProduct | null>(null)
const assets = ref<EcomProductAsset[]>([])
const assetForm = reactive<EcomProductAsset>({
  assetRole: 'white_bg_front',
  imageUrl: '',
})

async function loadProducts() {
  loading.value = true
  try {
    products.value = await commerceApi.listProducts({
      category: category.value || undefined,
      keyword: keyword.value || undefined,
    })
  } catch (err: unknown) {
    ElMessage.warning(err instanceof Error ? err.message : '加载商品失败（请先登录获取 Token）')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    id: undefined,
    name: '',
    skuCode: '',
    category: 'general',
    targetAudience: '',
    priceOffer: '',
    primaryImageUrl: '',
  })
  formVisible.value = true
}

function openEdit(row: EcomProduct) {
  Object.assign(form, { ...row })
  formVisible.value = true
}

async function saveProduct() {
  if (!form.name.trim()) {
    ElMessage.warning('请填写商品名称')
    return
  }
  saving.value = true
  try {
    if (form.id) {
      await commerceApi.updateProduct(form.id, { ...form })
    } else {
      await commerceApi.createProduct({ ...form })
    }
    ElMessage.success('商品已保存')
    formVisible.value = false
    await loadProducts()
  } catch (err: unknown) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function removeProduct(row: EcomProduct) {
  if (!row.id) return
  await ElMessageBox.confirm(`确认删除商品「${row.name}」吗？`, '提示', { type: 'warning' })
  await commerceApi.deleteProduct(row.id)
  ElMessage.success('已删除')
  await loadProducts()
}

async function openAssets(row: EcomProduct) {
  if (!row.id) return
  activeProduct.value = row
  assetDrawerVisible.value = true
  assets.value = await commerceApi.listProductAssets(row.id)
}

async function addAsset() {
  if (!activeProduct.value?.id || !assetForm.imageUrl.trim()) {
    ElMessage.warning('请填写商品图片直链')
    return
  }
  await commerceApi.addProductAsset(activeProduct.value.id, { ...assetForm })
  assetForm.imageUrl = ''
  assets.value = await commerceApi.listProductAssets(activeProduct.value.id)
  await loadProducts()
  ElMessage.success('已加入商品锁形图集')
}

async function setPrimary(assetId: string | number) {
  if (!activeProduct.value?.id) return
  await commerceApi.setPrimaryAsset(activeProduct.value.id, assetId)
  assets.value = await commerceApi.listProductAssets(activeProduct.value.id)
  await loadProducts()
  ElMessage.success('已设为主锁形参考图')
}

onMounted(loadProducts)
</script>
